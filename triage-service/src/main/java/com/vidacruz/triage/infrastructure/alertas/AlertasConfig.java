package com.vidacruz.triage.infrastructure.alertas;

import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Composición del canal de alertas: el log estructurado siempre se emite; si hay webhook configurado,
 * el resultado de la entrega lo determina el webhook.
 */
@Configuration
class AlertasConfig {

    private static final Logger log = LoggerFactory.getLogger(AlertasConfig.class);
    static final String NOMBRE_RESILIENCIA = "alertas-webhook";

    @Bean
    NotificadorAlertas notificadorAlertas(AlertasProperties properties,
                                          WebClient.Builder webClientBuilder,
                                          CircuitBreakerRegistry circuitBreakerRegistry,
                                          RetryRegistry retryRegistry) {
        NotificadorAlertas porLog = new LogNotificadorAlertas(properties.sala());
        if (!properties.webhookConfigurado()) {
            log.warn("ALERTAS_WEBHOOK_URL no configurada: las alertas al equipo médico se emiten solo por log estructurado");
            return porLog;
        }
        NotificadorAlertas porWebhook = new WebhookNotificadorAlertas(webClientBuilder.build(), properties,
                circuitBreakerRegistry.circuitBreaker(NOMBRE_RESILIENCIA), retryRegistry.retry(NOMBRE_RESILIENCIA));
        log.info("Alertas al equipo médico: log estructurado + webhook");
        return alerta -> porLog.notificar(alerta).then(porWebhook.notificar(alerta)).onErrorResume(e -> Mono.just(false));
    }
}
