package com.vidacruz.asistente.infrastructure.messaging;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "asistente.consumidor")
record ConsumidorProperties(
        @DefaultValue("triaje.eventos") String topic,
        @DefaultValue("asistente-service") String grupo,
        @DefaultValue("true") boolean habilitado) {
}
