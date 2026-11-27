package com.vidacruz.triage.infrastructure.observabilidad;

import com.vidacruz.triage.application.port.out.MetricasTriaje;
import com.vidacruz.triage.domain.model.NivelTriaje;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * Métricas de negocio expuestas en /actuator/prometheus:
 * <ul>
 *   <li>{@code triage_clasificaciones_total{nivel}}</li>
 *   <li>{@code triage_escalamientos_total{nivel}}</li>
 *   <li>{@code triage_alertas_total{entregada}}</li>
 * </ul>
 */
@Component
class MicrometerMetricasTriaje implements MetricasTriaje {

    private final Map<NivelTriaje, Counter> clasificaciones = new EnumMap<>(NivelTriaje.class);
    private final Map<NivelTriaje, Counter> escalamientos = new EnumMap<>(NivelTriaje.class);
    private final Counter alertasEntregadas;
    private final Counter alertasFallidas;

    MicrometerMetricasTriaje(MeterRegistry registry) {
        for (NivelTriaje nivel : NivelTriaje.values()) {
            clasificaciones.put(nivel, Counter.builder("triage.clasificaciones")
                    .description("Pacientes clasificados por nivel de triaje")
                    .tag("nivel", nivel.name()).register(registry));
            escalamientos.put(nivel, Counter.builder("triage.escalamientos")
                    .description("Pacientes escalados por superar el SLA, por nivel")
                    .tag("nivel", nivel.name()).register(registry));
        }
        alertasEntregadas = Counter.builder("triage.alertas").description("Alertas al equipo médico")
                .tag("entregada", "true").register(registry);
        alertasFallidas = Counter.builder("triage.alertas").description("Alertas al equipo médico")
                .tag("entregada", "false").register(registry);
    }

    @Override
    public void clasificacion(NivelTriaje nivel) {
        clasificaciones.get(nivel).increment();
    }

    @Override
    public void escalamiento(NivelTriaje nivel) {
        escalamientos.get(nivel).increment();
    }

    @Override
    public void alertaEntregada(boolean entregada) {
        (entregada ? alertasEntregadas : alertasFallidas).increment();
    }
}
