package com.vidacruz.triage.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento de integración publicado en {@code triaje.eventos}. Ver docs/eventos.md para el contrato JSON.
 * La clave de partición es el {@code pacienteId}, lo que garantiza orden por paciente.
 */
public record EventoTriaje(
        UUID eventoId,
        TipoEvento tipo,
        UUID pacienteId,
        NivelTriaje nivel,
        EstadoPaciente estadoAnterior,
        EstadoPaciente estadoNuevo,
        boolean escalado,
        int slaMinutos,
        Instant ocurridoEn) {

    public static EventoTriaje registrado(Paciente p) {
        return new EventoTriaje(UUID.randomUUID(), TipoEvento.PACIENTE_REGISTRADO, p.id(), p.nivel(),
                null, p.estado(), p.escalado(), p.slaMinutos(), p.fechaRegistro());
    }

    public static EventoTriaje transicion(Paciente anterior, Paciente nuevo) {
        return new EventoTriaje(UUID.randomUUID(), TipoEvento.paraTransicion(nuevo.estado()), nuevo.id(), nuevo.nivel(),
                anterior.estado(), nuevo.estado(), nuevo.escalado(), nuevo.slaMinutos(), nuevo.fechaEstadoActual());
    }

    public static EventoTriaje escalado(Paciente p) {
        return new EventoTriaje(UUID.randomUUID(), TipoEvento.PACIENTE_ESCALADO, p.id(), p.nivel(),
                p.estado(), p.estado(), true, p.slaMinutos(), p.fechaEscalado());
    }
}
