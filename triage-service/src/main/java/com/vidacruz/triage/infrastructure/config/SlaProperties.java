package com.vidacruz.triage.infrastructure.config;

import com.vidacruz.triage.application.port.out.PoliticaSla;
import com.vidacruz.triage.domain.model.NivelTriaje;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

/**
 * RN-02 configurable (RF-03): {@code triage.sla.niveles.CRITICO=5m}, etc.
 * Falla en el arranque si falta algún nivel: nunca se registra un paciente sin SLA.
 */
@ConfigurationProperties(prefix = "triage.sla")
public class SlaProperties implements PoliticaSla {

    private final Map<NivelTriaje, Duration> niveles = new EnumMap<>(NivelTriaje.class);

    public Map<NivelTriaje, Duration> getNiveles() {
        return niveles;
    }

    @jakarta.annotation.PostConstruct
    void validar() {
        for (NivelTriaje nivel : NivelTriaje.values()) {
            Duration sla = niveles.get(nivel);
            if (sla == null || sla.isZero() || sla.isNegative()) {
                throw new IllegalStateException("Falta configurar un SLA positivo para el nivel " + nivel + " (triage.sla.niveles." + nivel + ")");
            }
        }
    }

    @Override
    public Duration slaPara(NivelTriaje nivel) {
        return niveles.get(nivel);
    }
}
