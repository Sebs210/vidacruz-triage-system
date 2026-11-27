package com.vidacruz.triage.infrastructure.messaging;

import com.vidacruz.triage.domain.model.EventoTriaje;

import java.time.Instant;
import java.util.UUID;

/**
 * Contrato JSON del topic {@code triaje.eventos} (ver docs/eventos.md).
 * Versionado explícitamente para permitir evolución compatible.
 */
public record EventoTriajeMensaje(
        UUID eventoId,
        String tipo,
        int version,
        String origen,
        Instant ocurridoEn,
        PacienteMensaje paciente) {

    public static final int VERSION_ACTUAL = 1;
    public static final String ORIGEN = "triage-service";

    public record PacienteMensaje(
            UUID id,
            String nivel,
            int slaMinutos,
            String estadoAnterior,
            String estadoNuevo,
            boolean escalado) {
    }

    public static EventoTriajeMensaje desde(EventoTriaje e) {
        return new EventoTriajeMensaje(e.eventoId(), e.tipo().nombre(), VERSION_ACTUAL, ORIGEN, e.ocurridoEn(),
                new PacienteMensaje(e.pacienteId(), e.nivel().name(), e.slaMinutos(),
                        e.estadoAnterior() == null ? null : e.estadoAnterior().name(),
                        e.estadoNuevo().name(), e.escalado()));
    }
}
