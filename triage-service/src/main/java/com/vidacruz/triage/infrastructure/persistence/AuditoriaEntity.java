package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import com.vidacruz.triage.domain.model.TipoEvento;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

@Table("auditoria_clinica")
record AuditoriaEntity(
        @Id UUID id,
        UUID pacienteId,
        @Column("timestamp") Instant timestamp,
        String estadoAnterior,
        String estadoNuevo,
        String tipoEvento,
        String detalle) {

    static AuditoriaEntity desde(RegistroAuditoria r) {
        return new AuditoriaEntity(r.id(), r.pacienteId(), r.timestamp(),
                r.estadoAnterior() == null ? null : r.estadoAnterior().name(),
                r.estadoNuevo().name(), r.tipoEvento().name(), r.detalle());
    }

    RegistroAuditoria aDominio() {
        return new RegistroAuditoria(id, pacienteId, timestamp,
                estadoAnterior == null ? null : EstadoPaciente.valueOf(estadoAnterior),
                EstadoPaciente.valueOf(estadoNuevo), TipoEvento.valueOf(tipoEvento), detalle);
    }
}
