package com.vidacruz.asistente;

import com.vidacruz.asistente.domain.model.RespuestaAsistente;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@DisplayName("RF-04 A: consulta RAG sobre el corpus (consultas de ejemplo del enunciado)")
class AsistenteIT extends IntegracionBase {

    @Autowired WebTestClient client;
    @Autowired IaDePrueba.GeneradorConGuion generador;

    @BeforeEach
    void esperarCorpusIndexado() {
        generador.reiniciarCircuito();
        generador.prompts().clear();
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                client.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk()
                        .expectBody().jsonPath("$.status").isEqualTo("UP"));
    }

    private WebTestClient.ResponseSpec consultar(String pregunta) {
        return client.post().uri("/asistente/consulta").header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("pregunta", pregunta)).exchange();
    }

    @Test
    @DisplayName("1. crisis hipertensiva → contenido del PROTO-001 citado en fuentes")
    void crisisHipertensiva() {
        generador.responder(mensaje -> {
            assertThat(mensaje).contains("protocolo=\"PROTO-001\"").contains("seccion=\"Medidas iniciales\"");
            return Mono.just("""
                    {"encontrado": true,
                     "respuesta": "Reconfirmar la presión tras 5 minutos de reposo, no reducirla más de un 25% en la primera hora y vigilar signos de encefalopatía.",
                     "fuentes": [{"protocolo": "PROTO-001", "seccion": "Medidas iniciales"}]}
                    """);
        });

        consultar("¿Cuáles son las medidas iniciales ante una crisis hipertensiva?")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tipo").isEqualTo("CON_PROTOCOLO")
                .jsonPath("$.respuesta").value(r -> assertThat(r.toString()).contains("5 minutos de reposo"))
                .jsonPath("$.fuentes[0].protocolo").isEqualTo("PROTO-001")
                .jsonPath("$.fuentes[0].seccion").isEqualTo("Medidas iniciales");
        assertThat(generador.prompts()).hasSize(1);
    }

    @Test
    @DisplayName("2. antibiótico en sepsis → contenido del PROTO-002 citado")
    void sepsis() {
        generador.responder(mensaje -> {
            assertThat(mensaje).contains("protocolo=\"PROTO-002\"").contains("seccion=\"Acciones iniciales\"");
            return Mono.just("""
                    {"encontrado": true,
                     "respuesta": "El antibiótico de amplio espectro se administra en la primera hora, tras tomar lactato y hemocultivos.",
                     "fuentes": [{"protocolo": "PROTO-002", "seccion": "Acciones iniciales"}]}
                    """);
        });

        consultar("¿Cuándo se administra el primer antibiótico en sepsis?")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tipo").isEqualTo("CON_PROTOCOLO")
                .jsonPath("$.fuentes[0].protocolo").isEqualTo("PROTO-002")
                .jsonPath("$.fuentes[0].seccion").isEqualTo("Acciones iniciales");
    }

    @Test
    @DisplayName("3. diabetes tipo 2 → no hay protocolo: aviso explícito, sin fuentes, sin llamar al modelo")
    void diabetesSinProtocolo() {
        generador.fallar("no debería invocarse");

        consultar("¿Cuál es el tratamiento de primera línea para la diabetes tipo 2?")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tipo").isEqualTo("SIN_PROTOCOLO")
                .jsonPath("$.respuesta").isEqualTo(RespuestaAsistente.AVISO_SIN_PROTOCOLO)
                .jsonPath("$.fuentes").isEmpty();
        assertThat(generador.prompts()).isEmpty();
    }

    @Test
    @DisplayName("fuente inventada por el modelo → respuesta inválida, se devuelve el aviso")
    void fuenteInventada() {
        generador.responderJson("""
                {"encontrado": true, "respuesta": "Administrar labetalol 20 mg IV.",
                 "fuentes": [{"protocolo": "PROTO-777", "seccion": "Farmacología"}]}
                """);

        consultar("¿Cuáles son las medidas iniciales ante una crisis hipertensiva?")
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.tipo").isEqualTo("SIN_PROTOCOLO")
                .jsonPath("$.respuesta").value(r -> assertThat(r.toString()).doesNotContain("labetalol"))
                .jsonPath("$.fuentes").isEmpty();
    }

    @Test
    @DisplayName("modo degradado: el proveedor falla → 503 explícito; tras varios fallos el circuito se abre")
    void modoDegradado() {
        generador.fallar("proveedor caído");

        for (int i = 0; i < 4; i++) {
            consultar("¿Cuáles son las medidas iniciales ante una crisis hipertensiva?")
                    .expectStatus().isEqualTo(503)
                    .expectHeader().exists("Retry-After")
                    .expectBody()
                    .jsonPath("$.title").isEqualTo("Asistente clínico no disponible")
                    .jsonPath("$.modoDegradado").isEqualTo(true)
                    .jsonPath("$.detail").value(d -> assertThat(d.toString()).contains("modo degradado"));
        }
        // minimum-number-of-calls=4 y 100 % de fallos → circuito abierto: se rechaza sin invocar al proveedor
        int llamadasAntes = generador.prompts().size();
        consultar("¿Cuáles son las medidas iniciales ante una crisis hipertensiva?")
                .expectStatus().isEqualTo(503)
                .expectBody().jsonPath("$.circuitoAbierto").isEqualTo(true);
        assertThat(generador.prompts()).hasSize(llamadasAntes + 1); // el guion se invoca pero el breaker corta antes del proveedor real

        client.get().uri("/actuator/health").exchange().expectStatus().is2xxSuccessful()
                .expectBody().jsonPath("$.components.circuitBreakers.details.llm.details.state").isEqualTo("OPEN");

        // la parte B no depende del LLM y sigue respondiendo
        client.get().uri("/asistente/estado-urgencias").header("X-API-Key", API_KEY).exchange().expectStatus().isOk();
    }

    @Test
    void validacionYSeguridad() {
        consultar("hola").expectStatus().isBadRequest().expectBody().jsonPath("$.errores[0].campo").isEqualTo("pregunta");
        client.post().uri("/asistente/consulta").contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("pregunta", "¿Qué es la sepsis?"))
                .exchange().expectStatus().isUnauthorized();
        client.get().uri("/actuator/health/liveness").exchange().expectStatus().isOk();
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isOk()
                .expectBody(String.class).value(b -> assertThat(b).contains("asistente_consultas_total"));
    }
}
