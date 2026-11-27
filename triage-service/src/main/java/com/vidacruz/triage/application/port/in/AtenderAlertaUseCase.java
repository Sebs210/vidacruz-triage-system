package com.vidacruz.triage.application.port.in;

import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** RF-06: el equipo médico consulta y confirma (acknowledge) las alertas de escalamiento. */
public interface AtenderAlertaUseCase {

    Flux<AlertaEscalamiento> alertasPendientes();

    Mono<AlertaEscalamiento> atender(UUID alertaId, String atendidaPor);
}
