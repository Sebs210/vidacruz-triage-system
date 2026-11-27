package com.vidacruz.asistente.domain.exception;

/** El proveedor de IA no responde (timeout, error o circuito abierto) → modo degradado, HTTP 503. */
public class LlmNoDisponibleException extends RuntimeException {

    private final boolean circuitoAbierto;

    public LlmNoDisponibleException(String mensaje, Throwable causa, boolean circuitoAbierto) {
        super(mensaje, causa);
        this.circuitoAbierto = circuitoAbierto;
    }

    public boolean circuitoAbierto() {
        return circuitoAbierto;
    }
}
