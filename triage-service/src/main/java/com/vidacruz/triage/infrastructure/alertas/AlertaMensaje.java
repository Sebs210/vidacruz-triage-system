package com.vidacruz.triage.infrastructure.alertas;

import com.vidacruz.triage.domain.model.AlertaEscalamiento;

import java.time.Instant;
import java.util.UUID;

/**
 * Payload del webhook. Incluye {@code text} para compatibilidad directa con Slack / Teams (incoming webhooks)
 * y campos estructurados para receptores propios.
 */
record AlertaMensaje(
        String text,
        String tipo,
        String severidad,
        String sala,
        UUID alertaId,
        UUID pacienteId,
        String nombrePaciente,
        String nivel,
        int slaMinutos,
        long minutosEsperando,
        Instant creadaEn) {

    static AlertaMensaje desde(AlertaEscalamiento a, String sala) {
        String severidad = switch (a.nivel()) {
            case CRITICO -> "P1";
            case URGENTE -> "P2";
            case URGENTE_2 -> "P3";
            default -> "P4";
        };
        String texto = ":rotating_light: [%s] Paciente escalado en %s: %s (nivel %s) lleva %d min esperando consulta (SLA %d min). Alerta %s"
                .formatted(severidad, sala, a.nombrePaciente(), a.nivel(), a.minutosEsperando(), a.slaMinutos(), a.id());
        return new AlertaMensaje(texto, "PACIENTE_ESCALADO", severidad, sala, a.id(), a.pacienteId(), a.nombrePaciente(),
                a.nivel().name(), a.slaMinutos(), a.minutosEsperando(), a.creadaEn());
    }
}
