package com.vidacruz.asistente.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.asistente.application.port.in.ProcesarEventoTriajeUseCase;
import com.vidacruz.asistente.domain.model.EventoTriaje;
import com.vidacruz.asistente.domain.model.NivelTriaje;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;
import reactor.kafka.receiver.KafkaReceiver;
import reactor.kafka.receiver.ReceiverOptions;
import reactor.kafka.receiver.ReceiverRecord;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Consumidor reactivo de {@code triaje.eventos} con backpressure real: {@link KafkaReceiver} solo pide más
 * registros cuando el pipeline los procesa. Cada evento se aplica a la vista y luego se confirma su offset
 * (at-least-once; la vista es idempotente). Un mensaje malformado se registra y se descarta para no bloquear la partición.
 */
@Component
class ConsumidorEventosTriaje implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ConsumidorEventosTriaje.class);

    private final KafkaProperties kafkaProperties;
    private final ConsumidorProperties properties;
    private final ProcesarEventoTriajeUseCase procesar;
    private final ObjectMapper objectMapper;
    private volatile Disposable suscripcion;

    ConsumidorEventosTriaje(KafkaProperties kafkaProperties, ConsumidorProperties properties,
                            ProcesarEventoTriajeUseCase procesar, ObjectMapper objectMapper) {
        this.kafkaProperties = kafkaProperties;
        this.properties = properties;
        this.procesar = procesar;
        this.objectMapper = objectMapper;
    }

    @Override
    public void start() {
        if (!properties.habilitado()) {
            log.warn("Consumidor de triaje.eventos deshabilitado por configuración");
            return;
        }
        Map<String, Object> props = kafkaProperties.buildConsumerProperties();
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, properties.grupo());
        props.putIfAbsent(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);

        ReceiverOptions<String, String> opciones = ReceiverOptions.<String, String>create(props)
                .subscription(List.of(properties.topic()))
                .commitInterval(Duration.ofSeconds(1))
                .commitBatchSize(50)
                .addAssignListener(p -> log.info("Particiones asignadas: {}", p))
                .addRevokeListener(p -> log.info("Particiones revocadas: {}", p));

        suscripcion = KafkaReceiver.create(opciones)
                .receive()
                .concatMap(this::procesarRegistro, 1)
                .retryWhen(Retry.backoff(Long.MAX_VALUE, Duration.ofSeconds(1)).maxBackoff(Duration.ofSeconds(30))
                        .doBeforeRetry(s -> log.error("Consumidor de Kafka reiniciándose tras error: {}", s.failure().toString())))
                .subscribe();
        log.info("Consumidor de {} iniciado (grupo {})", properties.topic(), properties.grupo());
    }

    private Mono<Void> procesarRegistro(ReceiverRecord<String, String> registro) {
        return Mono.fromCallable(() -> parsear(registro.value()))
                .flatMap(procesar::procesar)
                .doOnSuccess(v -> log.debug("Evento aplicado {}-{}@{}", registro.topic(), registro.partition(), registro.offset()))
                .onErrorResume(MensajeInvalidoException.class, e -> {
                    log.error("Mensaje inválido descartado en {}-{}@{}: {}", registro.topic(), registro.partition(), registro.offset(), e.getMessage());
                    return Mono.empty();
                })
                .doFinally(s -> registro.receiverOffset().acknowledge());
    }

    EventoTriaje parsear(String json) {
        try {
            JsonNode n = objectMapper.readTree(json);
            JsonNode paciente = n.path("paciente");
            String tipo = n.path("tipo").asText();
            if (tipo.isBlank() || paciente.path("id").asText().isBlank()) {
                throw new MensajeInvalidoException("faltan 'tipo' o 'paciente.id'");
            }
            return new EventoTriaje(
                    UUID.fromString(n.path("eventoId").asText()),
                    tipo,
                    Instant.parse(n.path("ocurridoEn").asText()),
                    UUID.fromString(paciente.path("id").asText()),
                    NivelTriaje.valueOf(paciente.path("nivel").asText()),
                    paciente.path("estadoNuevo").asText());
        } catch (MensajeInvalidoException e) {
            throw e;
        } catch (Exception e) {
            throw new MensajeInvalidoException(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    static class MensajeInvalidoException extends RuntimeException {
        MensajeInvalidoException(String m) {
            super(m);
        }
    }

    @Override
    public void stop() {
        if (suscripcion != null) {
            suscripcion.dispose();
        }
    }

    @Override
    public boolean isRunning() {
        return suscripcion != null && !suscripcion.isDisposed();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }
}
