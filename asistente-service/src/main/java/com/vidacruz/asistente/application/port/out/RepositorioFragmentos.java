package com.vidacruz.asistente.application.port.out;

import com.vidacruz.asistente.domain.model.Fragmento;
import com.vidacruz.asistente.domain.model.FragmentoRelevante;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Vector store del corpus (pgvector vía R2DBC, ADR-004). */
public interface RepositorioFragmentos {

    Mono<Void> guardar(Fragmento fragmento, float[] embedding);

    /** Fragmentos ordenados por similitud coseno descendente, solo los que superan {@code similitudMinima}. */
    Flux<FragmentoRelevante> buscarSimilares(float[] consulta, int maximo, double similitudMinima);

    Mono<Long> contar();

    Mono<Void> reemplazarTodo();

    Mono<String> versionIndexada();

    Mono<Void> registrarVersion(String checksum);
}
