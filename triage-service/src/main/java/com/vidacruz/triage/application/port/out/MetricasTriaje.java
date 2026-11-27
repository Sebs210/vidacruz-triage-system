package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.NivelTriaje;

/** Métricas de negocio (Micrometer en infraestructura): clasificaciones por nivel, escalamientos y alertas. */
public interface MetricasTriaje {

    void clasificacion(NivelTriaje nivel);

    void escalamiento(NivelTriaje nivel);

    void alertaEntregada(boolean entregada);

    MetricasTriaje NOOP = new MetricasTriaje() {
        @Override public void clasificacion(NivelTriaje nivel) { }
        @Override public void escalamiento(NivelTriaje nivel) { }
        @Override public void alertaEntregada(boolean entregada) { }
    };
}
