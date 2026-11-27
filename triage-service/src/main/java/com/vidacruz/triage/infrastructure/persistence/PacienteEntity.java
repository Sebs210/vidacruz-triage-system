package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.domain.model.NivelTriaje;
import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.SignosVitales;
import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Table("paciente")
record PacienteEntity(
        @Id UUID id,
        String nombreCompleto,
        int edad,
        int frecuenciaCardiaca,
        int presionSistolica,
        int presionDiastolica,
        int spo2,
        BigDecimal temperatura,
        int dolor,
        int gcs,
        String quejaPrincipal,
        String nivel,
        int slaMinutos,
        String estado,
        boolean escalado,
        Instant fechaRegistro,
        Instant fechaEstadoActual,
        Instant fechaPrimeraConsulta,
        Instant fechaEscalado) {

    static PacienteEntity desde(Paciente p) {
        SignosVitales sv = p.signosVitales();
        return new PacienteEntity(p.id(), p.nombreCompleto(), p.edad(), sv.frecuenciaCardiaca(), sv.presionSistolica(),
                sv.presionDiastolica(), sv.spo2(), sv.temperatura(), sv.dolor(), sv.gcs(), p.quejaPrincipal(),
                p.nivel().name(), p.slaMinutos(), p.estado().name(), p.escalado(), p.fechaRegistro(),
                p.fechaEstadoActual(), p.fechaPrimeraConsulta(), p.fechaEscalado());
    }

    Paciente aDominio() {
        SignosVitales sv = new SignosVitales(frecuenciaCardiaca, presionSistolica, presionDiastolica, spo2, temperatura, dolor, gcs);
        return new Paciente(id, nombreCompleto, edad, sv, quejaPrincipal, NivelTriaje.valueOf(nivel), slaMinutos,
                EstadoPaciente.valueOf(estado), escalado, fechaRegistro, fechaEstadoActual, fechaPrimeraConsulta, fechaEscalado);
    }
}
