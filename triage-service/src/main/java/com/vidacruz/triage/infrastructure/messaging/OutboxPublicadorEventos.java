package com.vidacruz.triage.infrastructure.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.triage.application.port.out.PublicadorEventos;
import com.vidacruz.triage.domain.model.EventoTriaje;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.NoTransactionException;
import org.springframework.transaction.reactive.TransactionSynchronization;
import org.springframework.transaction.reactive.TransactionSynchronizationManager;
import reactor.core.publisher.Mono;

import java.time.Clock;

/**
 * Implementación Outbox (ADR-003): el evento se inserta en {@code evento_outbox} dentro de la transacción
 * del caso de uso. Tras el commit se "despierta" al relé para minimizar la latencia de publicación.
 */
@Component
class OutboxPublicadorEventos implements PublicadorEventos {

    private static final String SQL_INSERT = """
            INSERT INTO evento_outbox (id, tipo, clave, payload, creado_en, intentos)
            VALUES (:id, :tipo, :clave, :payload, :creadoEn, 0)
            """;

    private final DatabaseClient client;
    private final ObjectMapper objectMapper;
    private final OutboxRelay relay;
    private final Clock clock;

    OutboxPublicadorEventos(DatabaseClient client, ObjectMapper objectMapper, OutboxRelay relay, Clock clock) {
        this.client = client;
        this.objectMapper = objectMapper;
        this.relay = relay;
        this.clock = clock;
    }

    @Override
    public Mono<Void> publicar(EventoTriaje evento) {
        return Mono.fromCallable(() -> objectMapper.writeValueAsString(EventoTriajeMensaje.desde(evento)))
                .onErrorMap(JsonProcessingException.class, e -> new IllegalStateException("No se pudo serializar el evento " + evento.eventoId(), e))
                .flatMap(payload -> client.sql(SQL_INSERT)
                        .bind("id", evento.eventoId())
                        .bind("tipo", evento.tipo().nombre())
                        .bind("clave", evento.pacienteId().toString())
                        .bind("payload", payload)
                        .bind("creadoEn", clock.instant())
                        .fetch().rowsUpdated())
                .then(despertarRelayTrasCommit());
    }

    private Mono<Void> despertarRelayTrasCommit() {
        return TransactionSynchronizationManager.forCurrentTransaction()
                .flatMap(tsm -> {
                    if (tsm.isSynchronizationActive()) {
                        tsm.registerSynchronization(new TransactionSynchronization() {
                            @Override
                            public Mono<Void> afterCommit() {
                                return Mono.fromRunnable(relay::despertar);
                            }
                        });
                    }
                    return Mono.<Void>empty();
                })
                // Sin transacción activa (p. ej. tests unitarios): el relé periódico lo recogerá igualmente.
                .onErrorResume(NoTransactionException.class, e -> Mono.fromRunnable(relay::despertar));
    }
}
