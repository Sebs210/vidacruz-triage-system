package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import com.vidacruz.triage.domain.model.NivelTriaje;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

@Table("alerta_escalamiento")
record AlertaEntity(
        @Id UUID id,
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

    static AlertaEntity desde(AlertaEscalamiento a) {
        return new AlertaEntity(a.id(), a.pacienteId(), a.nombrePaciente(), a.nivel().name(), a.slaMinutos(),
                a.minutosEsperando(), a.creadaEn(), a.estadoEntrega().name(), a.entregadaEn(), a.atendidaEn(), a.atendidaPor());
    }

    AlertaEscalamiento aDominio() {
        return new AlertaEscalamiento(id, pacienteId, nombrePaciente, NivelTriaje.valueOf(nivel), slaMinutos, minutosEsperando,
                creadaEn, AlertaEscalamiento.EstadoEntrega.valueOf(estadoEntrega), entregadaEn, atendidaEn, atendidaPor);
    }
}
