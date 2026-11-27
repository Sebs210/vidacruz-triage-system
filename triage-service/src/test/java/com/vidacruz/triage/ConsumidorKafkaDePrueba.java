package com.vidacruz.triage;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Consume {@code triaje.eventos} en un hilo propio y acumula los mensajes recibidos para las aserciones. */
public class ConsumidorKafkaDePrueba implements AutoCloseable {

    public record Mensaje(String clave, JsonNode cuerpo, Map<String, String> headers) {
        public String tipo() {
            return cuerpo.get("tipo").asText();
        }

        public String pacienteId() {
            return cuerpo.get("paciente").get("id").asText();
        }
    }

    private final List<Mensaje> recibidos = new CopyOnWriteArrayList<>();
    private final KafkaConsumer<String, String> consumer;
    private final Thread hilo;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile boolean activo = true;

    public ConsumidorKafkaDePrueba(String bootstrap, String topic) {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // Detectar rápido particiones nuevas (el topic se crea/amplía al arrancar el contexto)
        props.put(ConsumerConfig.METADATA_MAX_AGE_CONFIG, 500);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        consumer = new KafkaConsumer<>(props);
        consumer.subscribe(List.of(topic));
        hilo = new Thread(() -> {
            try {
                while (activo) {
                    for (ConsumerRecord<String, String> r : consumer.poll(Duration.ofMillis(200))) {
                        Map<String, String> headers = new java.util.HashMap<>();
                        r.headers().forEach(h -> headers.put(h.key(), new String(h.value())));
                        try {
                            recibidos.add(new Mensaje(r.key(), mapper.readTree(r.value()), headers));
                        } catch (Exception e) {
                            throw new IllegalStateException("Mensaje no JSON en el topic: " + r.value(), e);
                        }
                    }
                }
            } finally {
                consumer.close();
            }
        }, "consumidor-prueba");
        hilo.setDaemon(true);
        hilo.start();
    }

    public List<Mensaje> recibidos() {
        return recibidos;
    }

    public List<Mensaje> dePaciente(String pacienteId) {
        return recibidos.stream().filter(m -> m.pacienteId().equals(pacienteId)).toList();
    }

    @Override
    public void close() {
        activo = false;
    }
}
