package com.vidacruz.triage.infrastructure.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param topicEventos nombre del topic de eventos de triaje
 * @param intervalo    frecuencia del barrido periódico del outbox (además del disparo tras cada commit)
 * @param tamanoLote   máximo de eventos por lote
 * @param habilitado   permite apagar el relé (tests sin Kafka)
 */
@ConfigurationProperties(prefix = "triage.outbox")
public record OutboxProperties(
        @DefaultValue("triaje.eventos") String topicEventos,
        @DefaultValue("1s") Duration intervalo,
        @DefaultValue("100") int tamanoLote,
        @DefaultValue("true") boolean habilitado) {
}
