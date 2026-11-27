package com.vidacruz.asistente.application.port.out;

import reactor.core.publisher.Mono;

/** Modelo generativo. Devuelve el texto completo de la respuesta. Errores → {@code LlmNoDisponibleException}. */
public interface GeneradorRespuestas {

    Mono<String> generar(String instruccionesSistema, String mensajeUsuario);
}
