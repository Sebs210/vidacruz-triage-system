package com.vidacruz.triage.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * Entrada de auditoría clínica (RN-04). Es append-only: ni la API ni el usuario de base de datos
 * de la aplicación pueden borrarla (ver migración V1, trigger {@code auditoria_inmutable}).
 */
public record RegistroAuditoria(
        UUID id,
        UUID pacienteId,
        Instant timestamp,
        EstadoPaciente estadoAnterior,
        EstadoPaciente estadoNuevo,
        TipoEvento tipoEvento,
        String detalle) {

    public static RegistroAuditoria de(UUID pacienteId,
                                       Instant timestamp,
                                       EstadoPaciente estadoAnterior,
                                       EstadoPaciente estadoNuevo,
                                       TipoEvento tipoEvento,
                                       String detalle) {
        return new RegistroAuditoria(UUID.randomUUID(), pacienteId, timestamp, estadoAnterior, estadoNuevo, tipoEvento, detalle);
    }
}
