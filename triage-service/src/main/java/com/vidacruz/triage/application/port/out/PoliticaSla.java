package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.NivelTriaje;

import java.time.Duration;

/** SLA por nivel (RN-02). La implementación lee los valores de configuración (RF-03: deben ser configurables). */
public interface PoliticaSla {

    Duration slaPara(NivelTriaje nivel);

    default int slaMinutos(NivelTriaje nivel) {
        return (int) slaPara(nivel).toMinutes();
    }
}
