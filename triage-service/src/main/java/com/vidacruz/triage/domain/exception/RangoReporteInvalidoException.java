package com.vidacruz.triage.domain.exception;

/** Rango de fechas inválido para el reporte (RF-05) → HTTP 400. */
public class RangoReporteInvalidoException extends RuntimeException {

    public RangoReporteInvalidoException(String mensaje) {
        super(mensaje);
    }
}
