package com.vidacruz.asistente.domain.model;

import java.time.Instant;
import java.util.UUID;

/** Proyección del evento de {@code triaje.eventos} que necesita la vista de urgencias. */
public record EventoTriaje(UUID eventoId, String tipo, Instant ocurridoEn, UUID pacienteId, NivelTriaje nivel, String estadoNuevo) {

    public boolean esAlta() {
        return "ALTA".equals(estadoNuevo) || "paciente_alta".equals(tipo);
    }
}
