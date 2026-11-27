package com.vidacruz.triage.application.port.in;

import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** RF-02: consulta de un paciente con su estado, flags y tiempo en el estado actual. */
public interface ConsultarPacienteUseCase {

    Mono<DetallePaciente> consultar(UUID pacienteId);

    record DetallePaciente(Paciente paciente, Duration tiempoEnEstadoActual, List<RegistroAuditoria> auditoria) {
    }
}
