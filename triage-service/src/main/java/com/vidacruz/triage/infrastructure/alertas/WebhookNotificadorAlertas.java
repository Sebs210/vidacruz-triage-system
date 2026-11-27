package com.vidacruz.triage.infrastructure.alertas;

import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.github.resilience4j.reactor.retry.RetryOperator;
import io.github.resilience4j.retry.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Entrega por HTTP (WebClient, no bloqueante) protegida con retry + circuit breaker de Resilience4j.
 * Cualquier fallo se traduce en {@code false}: el escalamiento ya quedó persistido y auditado.
 */
class WebhookNotificadorAlertas implements NotificadorAlertas {

    private static final Logger log = LoggerFactory.getLogger(WebhookNotificadorAlertas.class);

    private final WebClient webClient;
    private final AlertasProperties properties;
    private final CircuitBreaker circuitBreaker;
    private final Retry retry;

    WebhookNotificadorAlertas(WebClient webClient, AlertasProperties properties, CircuitBreaker circuitBreaker, Retry retry) {
        this.webClient = webClient;
        this.properties = properties;
        this.circuitBreaker = circuitBreaker;
        this.retry = retry;
    }

    @Override
    public Mono<Boolean> notificar(AlertaEscalamiento alerta) {
        return webClient.post()
                .uri(properties.webhookUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(AlertaMensaje.desde(alerta, properties.sala()))
                .retrieve()
                .toBodilessEntity()
                .timeout(properties.timeout())
                .transformDeferred(RetryOperator.of(retry))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .map(r -> r.getStatusCode().is2xxSuccessful())
                .doOnNext(ok -> log.info("Alerta {} entregada por webhook: {}", alerta.id(), ok))
                .onErrorResume(e -> {
                    log.warn("No se pudo entregar la alerta {} por webhook: {}", alerta.id(), e.toString());
                    return Mono.just(false);
                });
    }
}
