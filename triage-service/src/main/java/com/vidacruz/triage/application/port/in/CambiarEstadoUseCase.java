package com.vidacruz.triage.application.port.in;

import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.domain.model.Paciente;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** RF-02: flujo de estados clínicos. */
public interface CambiarEstadoUseCase {

    Mono<Paciente> cambiarEstado(UUID pacienteId, EstadoPaciente nuevoEstado);
}
