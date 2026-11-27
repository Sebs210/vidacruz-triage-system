package com.vidacruz.triage.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.vidacruz.triage.application.port.in.ConsultarPacienteUseCase.DetallePaciente;
import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import com.vidacruz.triage.domain.model.SignosVitales;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record PacienteResponse(
        UUID id,
        String nombreCompleto,
        int edad,
        SignosVitalesResponse signosVitales,
        String quejaPrincipal,
        String nivel,
        int slaMinutos,
        String estado,
        Flags flags,
        Instant fechaRegistro,
        Instant fechaEstadoActual,
        Instant fechaPrimeraConsulta,
        Instant fechaEscalado,
        Instant limiteSla,
        Long tiempoEnEstadoActualSegundos,
        String tiempoEnEstadoActual,
        List<AuditoriaResponse> auditoria) {

    public record SignosVitalesResponse(int frecuenciaCardiaca, int presionSistolica, int presionDiastolica, int spo2,
                                        BigDecimal temperatura, int dolor, int gcs) {
        static SignosVitalesResponse desde(SignosVitales sv) {
            return new SignosVitalesResponse(sv.frecuenciaCardiaca(), sv.presionSistolica(), sv.presionDiastolica(),
                    sv.spo2(), sv.temperatura(), sv.dolor(), sv.gcs());
        }
    }

    /** Flags de estado del paciente: escalado (persistente) y si su SLA ya venció. */
    public record Flags(boolean escalado, boolean slaVencido) {
    }

    public record AuditoriaResponse(UUID id, Instant timestamp, String estadoAnterior, String estadoNuevo, String tipoEvento, String detalle) {
        static AuditoriaResponse desde(RegistroAuditoria r) {
            return new AuditoriaResponse(r.id(), r.timestamp(), r.estadoAnterior() == null ? null : r.estadoAnterior().name(),
                    r.estadoNuevo().name(), r.tipoEvento().nombre(), r.detalle());
        }
    }

    /** Respuesta del registro (RF-01): incluye id, nivel, slaMinutos, estado y fechaRegistro. */
    public static PacienteResponse desde(Paciente p, Instant ahora) {
        return new PacienteResponse(p.id(), p.nombreCompleto(), p.edad(), SignosVitalesResponse.desde(p.signosVitales()),
                p.quejaPrincipal(), p.nivel().name(), p.slaMinutos(), p.estado().name(),
                new Flags(p.escalado(), p.estado().esEscalable() && p.superoSla(ahora)),
                p.fechaRegistro(), p.fechaEstadoActual(), p.fechaPrimeraConsulta(), p.fechaEscalado(), p.limiteSla(),
                null, null, null);
    }

    /** Respuesta de consulta (RF-02): datos completos + tiempo en el estado actual + auditoría. */
    public static PacienteResponse desde(DetallePaciente d, Instant ahora) {
        Paciente p = d.paciente();
        Duration t = d.tiempoEnEstadoActual();
        return new PacienteResponse(p.id(), p.nombreCompleto(), p.edad(), SignosVitalesResponse.desde(p.signosVitales()),
                p.quejaPrincipal(), p.nivel().name(), p.slaMinutos(), p.estado().name(),
                new Flags(p.escalado(), p.estado().esEscalable() && p.superoSla(ahora)),
                p.fechaRegistro(), p.fechaEstadoActual(), p.fechaPrimeraConsulta(), p.fechaEscalado(), p.limiteSla(),
                t.getSeconds(), t.toString(),
                d.auditoria().stream().map(AuditoriaResponse::desde).toList());
    }
}
