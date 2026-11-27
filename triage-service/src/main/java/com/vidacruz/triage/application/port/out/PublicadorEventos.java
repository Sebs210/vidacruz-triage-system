package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.EventoTriaje;
import reactor.core.publisher.Mono;

/**
 * Publica eventos de integración. La implementación usa el patrón Outbox (ADR-003): el evento se persiste
 * en la misma transacción que el cambio de estado y un relé lo envía a Kafka.
 */
public interface PublicadorEventos {

    Mono<Void> publicar(EventoTriaje evento);
}
