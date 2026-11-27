package com.vidacruz.asistente.infrastructure.ia;

import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import org.springframework.ai.embedding.EmbeddingModel;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.List;

/**
 * Adaptador Spring AI para embeddings. El cliente de embeddings de Spring AI es síncrono, por lo que la llamada
 * se despacha a {@code boundedElastic}: nunca se ejecuta sobre el event loop de Netty.
 */
class SpringAiEmbeddings implements ProveedorEmbeddings {

    private final EmbeddingModel modelo;
    private final CircuitBreaker circuitBreaker;
    private final Duration timeout;

    SpringAiEmbeddings(EmbeddingModel modelo, CircuitBreaker circuitBreaker, Duration timeout) {
        this.modelo = modelo;
        this.circuitBreaker = circuitBreaker;
        this.timeout = timeout;
    }

    @Override
    public Mono<float[]> embed(String texto) {
        return Mono.fromCallable(() -> modelo.embed(texto))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(timeout)
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .onErrorMap(ErroresLlm::traducir);
    }

    @Override
    public Mono<List<float[]>> embedTodos(List<String> textos) {
        return Mono.fromCallable(() -> modelo.embed(textos))
                .subscribeOn(Schedulers.boundedElastic())
                .timeout(timeout.multipliedBy(Math.max(1, textos.size() / 10 + 1)))
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .onErrorMap(ErroresLlm::traducir);
    }
}
