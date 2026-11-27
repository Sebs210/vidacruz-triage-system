package com.vidacruz.triage.infrastructure.alertas;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Canal de alertas al equipo médico (RF-06, ADR-005).
 *
 * @param webhookUrl URL del webhook (Slack/Teams/PagerDuty/cualquier receptor HTTP). Vacío = solo log estructurado.
 * @param timeout    tiempo máximo de entrega por intento
 * @param sala       identificador de la sala de urgencias que se incluye en la alerta
 */
@ConfigurationProperties(prefix = "triage.alertas")
public record AlertasProperties(
        @DefaultValue("") String webhookUrl,
        @DefaultValue("3s") Duration timeout,
        @DefaultValue("urgencias-principal") String sala) {

    public boolean webhookConfigurado() {
        return webhookUrl != null && !webhookUrl.isBlank();
    }
}
