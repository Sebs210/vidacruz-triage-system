package com.vidacruz.triage.infrastructure.messaging;

import com.vidacruz.triage.infrastructure.persistence.EventoOutboxAcceso;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.kafka.sender.KafkaSender;
import reactor.kafka.sender.SenderRecord;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

/**
 * Relé del outbox: toma lotes pendientes con {@code FOR UPDATE SKIP LOCKED} (seguro con varias réplicas),
 * los envía a Kafka con {@link KafkaSender} y marca cada fila como publicada en la misma transacción.
 * Semántica at-least-once: si el proceso cae entre el envío y el commit, el evento se reenvía
 * (los consumidores deduplican por {@code eventoId}).
 *
 * Se dispara por intervalo y, además, inmediatamente después de cada commit que escribe en el outbox.
 */
@Component
public class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final EventoOutboxAcceso outbox;
    private final KafkaSender<String, String> sender;
    private final TransactionalOperator tx;
    private final Clock clock;
    private final OutboxProperties properties;
    private final Sinks.Many<Long> despertador = Sinks.many().multicast().onBackpressureBuffer(1, false);

    private volatile Disposable suscripcion;

    public OutboxRelay(EventoOutboxAcceso outbox,
                       KafkaSender<String, String> sender,
                       TransactionalOperator tx,
                       Clock clock,
                       OutboxProperties properties) {
        this.outbox = outbox;
        this.sender = sender;
        this.tx = tx;
        this.clock = clock;
        this.properties = properties;
    }

    /** Señal no bloqueante para procesar el outbox cuanto antes. Se ignora si ya hay una señal pendiente. */
    public void despertar() {
        despertador.tryEmitNext(System.nanoTime());
    }

    @Override
    public void start() {
        if (!properties.habilitado()) {
            log.warn("Relé del outbox deshabilitado por configuración");
            return;
        }
        suscripcion = Flux.merge(Flux.interval(properties.intervalo()), despertador.asFlux())
                .onBackpressureDrop()
                .concatMap(t -> drenar().onErrorResume(e -> {
                    log.error("Error publicando eventos del outbox: {}", e.toString());
                    return Mono.empty();
                }), 1)
                .subscribe();
        log.info("Relé del outbox iniciado (intervalo={}, lote={})", properties.intervalo(), properties.tamanoLote());
    }

    /** Publica lotes hasta vaciar el outbox. Devuelve el total publicado en esta pasada. */
    Mono<Integer> drenar() {
        return publicarLote().flatMap(n -> n >= properties.tamanoLote()
                ? Mono.defer(this::drenar).map(resto -> resto + n)
                : Mono.just(n));
    }

    private Mono<Integer> publicarLote() {
        Mono<Integer> lote = outbox.tomarPendientes(properties.tamanoLote())
                .collectList()
                .flatMap(pendientes -> pendientes.isEmpty() ? Mono.just(0) : enviar(pendientes));
        return tx.transactional(lote);
    }

    private Mono<Integer> enviar(List<EventoOutboxAcceso.Pendiente> pendientes) {
        Flux<SenderRecord<String, String, UUID>> registros = Flux.fromIterable(pendientes).map(p -> {
            ProducerRecord<String, String> record = new ProducerRecord<>(properties.topicEventos(), p.clave(), p.payload());
            record.headers()
                    .add(new RecordHeader("evento-id", p.id().toString().getBytes(StandardCharsets.UTF_8)))
                    .add(new RecordHeader("tipo-evento", p.tipo().getBytes(StandardCharsets.UTF_8)))
                    .add(new RecordHeader("content-type", "application/json".getBytes(StandardCharsets.UTF_8)));
            return SenderRecord.create(record, p.id());
        });

        return sender.send(registros)
                .concatMap(resultado -> {
                    UUID id = resultado.correlationMetadata();
                    if (resultado.exception() == null) {
                        log.debug("Evento {} publicado en {}-{}@{}", id, resultado.recordMetadata().topic(),
                                resultado.recordMetadata().partition(), resultado.recordMetadata().offset());
                        return outbox.marcarPublicado(id, clock.instant()).thenReturn(1);
                    }
                    log.warn("Fallo publicando evento {}: {}", id, resultado.exception().toString());
                    return outbox.registrarFallo(id, resultado.exception().toString()).thenReturn(0);
                })
                .reduce(0, Integer::sum);
    }

    @Override
    public void stop() {
        if (suscripcion != null) {
            suscripcion.dispose();
        }
        sender.close();
    }

    @Override
    public boolean isRunning() {
        return suscripcion != null && !suscripcion.isDisposed();
    }

    @Override
    public int getPhase() {
        // Arranca después de la infraestructura y se detiene antes que ella.
        return Integer.MAX_VALUE - 100;
    }
}
