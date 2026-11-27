package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import reactor.core.publisher.Mono;

/**
 * Canal de entrega de alertas al equipo médico (RF-06).
 *
 * @return {@code true} si la alerta fue entregada por el canal, {@code false} si no fue posible.
 *         Nunca debe emitir error: la entrega es best-effort y no puede afectar al escalamiento.
 */
public interface NotificadorAlertas {

    Mono<Boolean> notificar(AlertaEscalamiento alerta);
}
