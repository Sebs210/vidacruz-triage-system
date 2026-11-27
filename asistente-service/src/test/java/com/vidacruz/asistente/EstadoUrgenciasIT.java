package com.vidacruz.asistente;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@DisplayName("RF-04 B: estado de la urgencia reconstruido desde triaje.eventos")
class EstadoUrgenciasIT extends IntegracionBase {

    @Autowired WebTestClient client;

    private static String evento(String tipo, UUID paciente, String nivel, String estadoAnterior, String estadoNuevo) {
        return """
                {"eventoId":"%s","tipo":"%s","version":1,"origen":"triage-service","ocurridoEn":"%s",
                 "paciente":{"id":"%s","nivel":"%s","slaMinutos":5,"estadoAnterior":%s,"estadoNuevo":"%s","escalado":false}}
                """.formatted(UUID.randomUUID(), tipo, Instant.now(), paciente, nivel,
                estadoAnterior == null ? "null" : "\"" + estadoAnterior + "\"", estadoNuevo);
    }

    @Test
    void reconstruyeConteosPorNivelYEsIdempotente() throws Exception {
        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());

        UUID p1 = UUID.randomUUID(), p2 = UUID.randomUUID(), p3 = UUID.randomUUID(), p4 = UUID.randomUUID();
        try (KafkaProducer<String, String> productor = new KafkaProducer<>(props)) {
            String registradoP1 = evento("paciente_registrado", p1, "CRITICO", null, "REGISTRADO");
            productor.send(new ProducerRecord<>("triaje.eventos", p1.toString(), registradoP1)).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p1.toString(), registradoP1)).get(); // duplicado (at-least-once)
            productor.send(new ProducerRecord<>("triaje.eventos", p2.toString(), evento("paciente_registrado", p2, "CRITICO", null, "REGISTRADO"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p3.toString(), evento("paciente_registrado", p3, "URGENTE_2", null, "REGISTRADO"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p4.toString(), evento("paciente_registrado", p4, "NO_URGENTE", null, "REGISTRADO"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p3.toString(), evento("paciente_en_consulta", p3, "URGENTE_2", "REGISTRADO", "EN_CONSULTA"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p2.toString(), evento("paciente_escalado", p2, "CRITICO", "REGISTRADO", "REGISTRADO"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", p4.toString(), evento("paciente_alta", p4, "NO_URGENTE", "REGISTRADO", "ALTA"))).get();
            productor.send(new ProducerRecord<>("triaje.eventos", "basura", "esto no es json")).get(); // mensaje inválido: se descarta
            productor.send(new ProducerRecord<>("triaje.eventos", p1.toString(), evento("paciente_alta", p1, "CRITICO", "EN_CONSULTA", "ALTA"))).get();
        }

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            Map<String, Object> cuerpo = client.get().uri("/asistente/estado-urgencias").header("X-API-Key", API_KEY).exchange()
                    .expectStatus().isOk()
                    .expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() { })
                    .returnResult().getResponseBody();
            @SuppressWarnings("unchecked")
            Map<String, Object> porNivel = (Map<String, Object>) cuerpo.get("activosPorNivel");
            // p1: alta (fuera); p2: crítico escalado (activo); p3: urgente_2 en consulta (activo); p4: alta (fuera)
            assertThat(porNivel).containsEntry("CRITICO", 1).containsEntry("URGENTE", 0).containsEntry("URGENTE_2", 1)
                    .containsEntry("NO_URGENTE", 0).containsEntry("NO_URGENTE_2", 0);
            assertThat(cuerpo.get("totalActivos")).isEqualTo(2);
            assertThat(((Number) cuerpo.get("eventosProcesados")).intValue()).isGreaterThanOrEqualTo(9);
            assertThat(cuerpo.get("ultimoEvento")).isNotNull();
        });
    }
}
