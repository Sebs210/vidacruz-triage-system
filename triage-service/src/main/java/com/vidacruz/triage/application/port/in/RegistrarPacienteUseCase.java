package com.vidacruz.triage.application.port.in;

import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.SignosVitales;
import reactor.core.publisher.Mono;

/** RF-01: registro y clasificación automática. */
public interface RegistrarPacienteUseCase {

    Mono<Paciente> registrar(ComandoRegistrarPaciente comando);

    record ComandoRegistrarPaciente(
            String nombreCompleto,
            int edad,
            SignosVitales signosVitales,
            String quejaPrincipal) {
    }
}
