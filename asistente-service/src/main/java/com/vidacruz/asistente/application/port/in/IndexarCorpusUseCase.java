package com.vidacruz.asistente.application.port.in;

import reactor.core.publisher.Mono;

/** Indexa el corpus en el vector store si su versión cambió. Devuelve la cantidad de fragmentos indexados (0 si estaba al día). */
public interface IndexarCorpusUseCase {

    Mono<Integer> indexarSiHaceFalta();
}
