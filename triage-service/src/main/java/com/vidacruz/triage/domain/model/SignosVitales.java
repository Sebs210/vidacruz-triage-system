package com.vidacruz.triage.domain.model;

import java.math.BigDecimal;

/**
 * Signos vitales capturados en recepción. Los rangos válidos se validan en la capa de entrada (RF-01);
 * el dominio asume valores ya validados.
 */
public record SignosVitales(
        int frecuenciaCardiaca,
        int presionSistolica,
        int presionDiastolica,
        int spo2,
        BigDecimal temperatura,
        int dolor,
        int gcs) {

    public boolean temperaturaMayorOIgual(double valor) {
        return temperatura.compareTo(BigDecimal.valueOf(valor)) >= 0;
    }

    public boolean temperaturaMenor(double valor) {
        return temperatura.compareTo(BigDecimal.valueOf(valor)) < 0;
    }
}
