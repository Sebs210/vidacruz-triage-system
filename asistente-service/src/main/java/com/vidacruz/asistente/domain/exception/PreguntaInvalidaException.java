package com.vidacruz.asistente.domain.exception;

/** Pregunta vacía, demasiado corta o demasiado larga → HTTP 400. */
public class PreguntaInvalidaException extends RuntimeException {

    public PreguntaInvalidaException(String mensaje) {
        super(mensaje);
    }
}
