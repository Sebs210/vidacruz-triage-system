package com.vidacruz.triage.application.port.in;

import com.vidacruz.triage.domain.model.Paciente;
import reactor.core.publisher.Flux;

/** RF-03: evalúa los pacientes activos y escala los que superaron su SLA. Emite los pacientes escalados en esta pasada. */
public interface EscalarPacientesUseCase {

    Flux<Paciente> escalarPacientesVencidos();
}
