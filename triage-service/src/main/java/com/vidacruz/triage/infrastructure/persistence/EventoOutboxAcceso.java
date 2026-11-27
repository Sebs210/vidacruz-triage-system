package com.vidacruz.triage.infrastructure.persistence;

import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

/** Acceso al outbox para el relé. Debe invocarse dentro de una transacción (el bloqueo dura hasta el commit). */
@Repository
public class EventoOutboxAcceso {

    public record Pendiente(UUID id, String tipo, String clave, String payload, int intentos) {
    }

    private static final String SQL_PENDIENTES = """
            SELECT id, tipo, clave, payload, intentos
              FROM evento_outbox
             WHERE publicado_en IS NULL
             ORDER BY creado_en
             LIMIT :limite
             FOR UPDATE SKIP LOCKED
            """;

    private final DatabaseClient client;

    EventoOutboxAcceso(DatabaseClient client) {
        this.client = client;
    }

    public Flux<Pendiente> tomarPendientes(int limite) {
        return client.sql(SQL_PENDIENTES)
                .bind("limite", limite)
                .map((row, meta) -> new Pendiente(
                        row.get("id", UUID.class),
                        row.get("tipo", String.class),
                        row.get("clave", String.class),
                        row.get("payload", String.class),
                        row.get("intentos", Integer.class)))
                .all();
    }

    public Mono<Void> marcarPublicado(UUID id, Instant ahora) {
        return client.sql("UPDATE evento_outbox SET publicado_en = :ahora, intentos = intentos + 1, ultimo_error = NULL WHERE id = :id")
                .bind("ahora", ahora)
                .bind("id", id)
                .fetch().rowsUpdated().then();
    }

    public Mono<Void> registrarFallo(UUID id, String error) {
        return client.sql("UPDATE evento_outbox SET intentos = intentos + 1, ultimo_error = :error WHERE id = :id")
                .bind("error", error.length() > 1000 ? error.substring(0, 1000) : error)
                .bind("id", id)
                .fetch().rowsUpdated().then();
    }

    public Mono<Long> contarPendientes() {
        return client.sql("SELECT COUNT(*) AS n FROM evento_outbox WHERE publicado_en IS NULL")
                .map((row, meta) -> row.get("n", Long.class))
                .one();
    }
}
