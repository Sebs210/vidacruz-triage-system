package com.vidacruz.asistente.application.port.out;

import reactor.core.publisher.Mono;

import java.util.List;

/** Vectoriza texto. Los errores del proveedor se traducen a {@code LlmNoDisponibleException}. */
public interface ProveedorEmbeddings {

    Mono<float[]> embed(String texto);

    Mono<List<float[]>> embedTodos(List<String> textos);
}
