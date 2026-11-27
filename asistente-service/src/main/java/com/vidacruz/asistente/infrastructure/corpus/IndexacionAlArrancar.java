package com.vidacruz.asistente.infrastructure.corpus;

import com.vidacruz.asistente.application.port.in.IndexarCorpusUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.ReactiveHealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Lanza la indexación del corpus al arrancar sin bloquear el arranque. Expone el indicador de salud
 * {@code corpus} (incluido en readiness): el pod no recibe tráfico hasta que el corpus está indexado.
 * Si el proveedor de embeddings falla, reintenta con backoff indefinidamente.
 */
@Component("corpus")
class IndexacionAlArrancar implements ReactiveHealthIndicator {

    private static final Logger log = LoggerFactory.getLogger(IndexacionAlArrancar.class);

    private final IndexarCorpusUseCase indexar;
    private final AtomicReference<Health> estado = new AtomicReference<>(Health.down().withDetail("corpus", "pendiente de indexar").build());

    IndexacionAlArrancar(IndexarCorpusUseCase indexar) {
        this.indexar = indexar;
    }

    @EventListener(ApplicationReadyEvent.class)
    void alArrancar() {
        indexar.indexarSiHaceFalta()
                .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofSeconds(2)).maxBackoff(Duration.ofMinutes(1))
                        .doBeforeRetry(s -> {
                            estado.set(Health.down().withDetail("corpus", "reintentando indexación: " + s.failure().getMessage()).build());
                            log.warn("Indexación del corpus falló, reintentando: {}", s.failure().toString());
                        }))
                .subscribe(n -> estado.set(Health.up().withDetail("corpus", n == 0 ? "ya indexado" : "indexados " + n + " fragmentos").build()),
                        e -> estado.set(Health.down(e).build()));
    }

    @Override
    public Mono<Health> health() {
        return Mono.fromSupplier(estado::get);
    }
}
