package com.vidacruz.asistente.infrastructure.persistence;

import com.vidacruz.asistente.application.port.out.RepositorioFragmentos;
import com.vidacruz.asistente.domain.model.Fragmento;
import com.vidacruz.asistente.domain.model.FragmentoRelevante;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * pgvector por R2DBC: el vector viaja como literal {@code '[x,y,...]'::vector} y la similitud coseno
 * se calcula en la base de datos ({@code 1 - (embedding <=> consulta)}).
 */
@Repository
class FragmentoR2dbcAdapter implements RepositorioFragmentos {

    private static final String SQL_SIMILARES = """
            SELECT id, protocolo, titulo, seccion, contenido,
                   1 - (embedding <=> CAST(:consulta AS vector)) AS similitud
              FROM fragmento_protocolo
             WHERE 1 - (embedding <=> CAST(:consulta AS vector)) >= :minimo
             ORDER BY embedding <=> CAST(:consulta AS vector)
             LIMIT :maximo
            """;

    private final DatabaseClient client;

    FragmentoR2dbcAdapter(DatabaseClient client) {
        this.client = client;
    }

    @Override
    public Mono<Void> guardar(Fragmento f, float[] embedding) {
        return client.sql("""
                        INSERT INTO fragmento_protocolo (id, protocolo, titulo, seccion, contenido, embedding)
                        VALUES (:id, :protocolo, :titulo, :seccion, :contenido, CAST(:embedding AS vector))
                        """)
                .bind("id", f.id())
                .bind("protocolo", f.protocolo())
                .bind("titulo", f.titulo())
                .bind("seccion", f.seccion())
                .bind("contenido", f.contenido())
                .bind("embedding", aLiteral(embedding))
                .fetch().rowsUpdated().then();
    }

    @Override
    public Flux<FragmentoRelevante> buscarSimilares(float[] consulta, int maximo, double similitudMinima) {
        return client.sql(SQL_SIMILARES)
                .bind("consulta", aLiteral(consulta))
                .bind("minimo", similitudMinima)
                .bind("maximo", maximo)
                .map((row, meta) -> new FragmentoRelevante(
                        new Fragmento(row.get("id", UUID.class), row.get("protocolo", String.class), row.get("titulo", String.class),
                                row.get("seccion", String.class), row.get("contenido", String.class)),
                        row.get("similitud", Double.class)))
                .all();
    }

    @Override
    public Mono<Long> contar() {
        return client.sql("SELECT COUNT(*) AS n FROM fragmento_protocolo").map((row, meta) -> row.get("n", Long.class)).one();
    }

    @Override
    public Mono<Void> reemplazarTodo() {
        return client.sql("DELETE FROM fragmento_protocolo").fetch().rowsUpdated().then();
    }

    @Override
    public Mono<String> versionIndexada() {
        return client.sql("SELECT checksum FROM corpus_version WHERE id = 1").map((row, meta) -> row.get("checksum", String.class)).one();
    }

    @Override
    public Mono<Void> registrarVersion(String checksum) {
        return client.sql("""
                        INSERT INTO corpus_version (id, checksum, indexado_en) VALUES (1, :checksum, now())
                        ON CONFLICT (id) DO UPDATE SET checksum = EXCLUDED.checksum, indexado_en = now()
                        """)
                .bind("checksum", checksum)
                .fetch().rowsUpdated().then();
    }

    static String aLiteral(float[] v) {
        StringBuilder sb = new StringBuilder(v.length * 10).append('[');
        for (int i = 0; i < v.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(v[i]);
        }
        return sb.append(']').toString();
    }
}
