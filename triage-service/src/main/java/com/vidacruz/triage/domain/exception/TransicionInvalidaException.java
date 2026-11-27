package com.vidacruz.triage.domain.exception;

import com.vidacruz.triage.domain.model.EstadoPaciente;

import java.util.UUID;

/** Transición de estado no permitida por la máquina de estados (RF-02) → HTTP 409. */
public class TransicionInvalidaException extends RuntimeException {

    private final UUID pacienteId;
    private final EstadoPaciente estadoActual;
    private final EstadoPaciente estadoSolicitado;

    public TransicionInvalidaException(UUID pacienteId, EstadoPaciente estadoActual, EstadoPaciente estadoSolicitado) {
        super("Transición inválida para el paciente %s: %s → %s. Transiciones permitidas desde %s: %s"
                .formatted(pacienteId, estadoActual, estadoSolicitado, estadoActual,
                        estadoActual.transicionesPermitidas().isEmpty() ? "ninguna" : estadoActual.transicionesPermitidas()));
        this.pacienteId = pacienteId;
        this.estadoActual = estadoActual;
        this.estadoSolicitado = estadoSolicitado;
    }

    public UUID pacienteId() {
        return pacienteId;
    }

    public EstadoPaciente estadoActual() {
        return estadoActual;
    }

    public EstadoPaciente estadoSolicitado() {
        return estadoSolicitado;
    }
}
