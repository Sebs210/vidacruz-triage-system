package com.vidacruz.triage.domain.exception;

import java.util.UUID;

/** La alerta no existe → HTTP 404. */
public class AlertaNoEncontradaException extends RuntimeException {

    public AlertaNoEncontradaException(UUID id) {
        super("No existe una alerta con id " + id);
    }
}
