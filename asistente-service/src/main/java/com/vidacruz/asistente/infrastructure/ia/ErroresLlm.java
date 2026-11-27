package com.vidacruz.asistente.infrastructure.ia;

import com.vidacruz.asistente.domain.exception.LlmNoDisponibleException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;

import java.util.concurrent.TimeoutException;

/** Traduce cualquier fallo del proveedor a la excepción de dominio que dispara el modo degradado (503). */
final class ErroresLlm {

    private ErroresLlm() {
    }

    static Throwable traducir(Throwable e) {
        if (e instanceof LlmNoDisponibleException) {
            return e;
        }
        if (e instanceof CallNotPermittedException) {
            return new LlmNoDisponibleException("Circuito abierto hacia el proveedor de IA: se rechazan llamadas temporalmente", e, true);
        }
        if (e instanceof TimeoutException) {
            return new LlmNoDisponibleException("El proveedor de IA no respondió a tiempo", e, false);
        }
        return new LlmNoDisponibleException("El proveedor de IA devolvió un error: " + e.getClass().getSimpleName(), e, false);
    }
}
