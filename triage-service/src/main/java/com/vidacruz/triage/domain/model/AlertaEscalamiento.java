package com.vidacruz.triage.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Alerta al equipo médico generada cuando un paciente supera su SLA (RF-06).
 * Se persiste para trazabilidad y se entrega por el canal configurado (ver ADR-005).
 */
public record AlertaEscalamiento(
        UUID id,
        UUID pacienteId,
        String nombrePaciente,
        NivelTriaje nivel,
        int slaMinutos,
        long minutosEsperando,
        Instant creadaEn,
        EstadoEntrega estadoEntrega,
        Instant entregadaEn,
        Instant atendidaEn,
        String atendidaPor) {

    public enum EstadoEntrega { PENDIENTE, ENTREGADA, FALLIDA }

    public static AlertaEscalamiento nueva(Paciente paciente, Instant ahora) {
        long esperando = java.time.Duration.between(paciente.fechaRegistro(), ahora).toMinutes();
        return new AlertaEscalamiento(UUID.randomUUID(), paciente.id(), paciente.nombreCompleto(), paciente.nivel(),
                paciente.slaMinutos(), esperando, ahora, EstadoEntrega.PENDIENTE, null, null, null);
    }

    public boolean estaAtendida() {
        return atendidaEn != null;
    }
}
