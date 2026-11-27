package com.vidacruz.triage.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;

import java.time.Instant;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AlertaResponse(
        UUID id,
        UUID pacienteId,
        String nombrePaciente,
        String nivel,
        int slaMinutos,
        long minutosEsperando,
        Instant creadaEn,
        String estadoEntrega,
        Instant entregadaEn,
        Instant atendidaEn,
        String atendidaPor) {

    public static AlertaResponse desde(AlertaEscalamiento a) {
        return new AlertaResponse(a.id(), a.pacienteId(), a.nombrePaciente(), a.nivel().name(), a.slaMinutos(),
                a.minutosEsperando(), a.creadaEn(), a.estadoEntrega().name(), a.entregadaEn(), a.atendidaEn(), a.atendidaPor());
    }
}
