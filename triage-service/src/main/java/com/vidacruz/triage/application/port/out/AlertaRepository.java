package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

public interface AlertaRepository {

    Mono<AlertaEscalamiento> guardar(AlertaEscalamiento alerta);

    Mono<AlertaEscalamiento> actualizar(AlertaEscalamiento alerta);

    Mono<AlertaEscalamiento> buscarPorId(UUID id);

    Flux<AlertaEscalamiento> buscarPendientesDeAtencion();
}
