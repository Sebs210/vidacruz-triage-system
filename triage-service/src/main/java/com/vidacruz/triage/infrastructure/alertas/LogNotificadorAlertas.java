package com.vidacruz.triage.infrastructure.alertas;

import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import reactor.core.publisher.Mono;

import static net.logstash.logback.argument.StructuredArguments.kv;

/**
 * Canal mínimo garantizado: log estructurado con marker {@code ALERTA_ESCALAMIENTO}.
 * En Azure (Container Apps / AKS) estas líneas llegan a Log Analytics y pueden disparar reglas de alerta.
 */
class LogNotificadorAlertas implements NotificadorAlertas {

    private static final Logger log = LoggerFactory.getLogger("ALERTAS_EQUIPO_MEDICO");
    private static final Marker MARKER = MarkerFactory.getMarker("ALERTA_ESCALAMIENTO");

    private final String sala;

    LogNotificadorAlertas(String sala) {
        this.sala = sala;
    }

    @Override
    public Mono<Boolean> notificar(AlertaEscalamiento alerta) {
        return Mono.fromSupplier(() -> {
            AlertaMensaje m = AlertaMensaje.desde(alerta, sala);
            log.warn(MARKER, "{}", m.text(),
                    kv("alertaId", m.alertaId()), kv("pacienteId", m.pacienteId()), kv("nivel", m.nivel()),
                    kv("severidad", m.severidad()), kv("slaMinutos", m.slaMinutos()),
                    kv("minutosEsperando", m.minutosEsperando()), kv("sala", m.sala()));
            return true;
        });
    }
}
