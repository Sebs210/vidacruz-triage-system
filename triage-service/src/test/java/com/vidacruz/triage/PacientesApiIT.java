package com.vidacruz.triage;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Import(RelojDePrueba.Config.class)
@DisplayName("RF-01 / RF-02 API de pacientes")
class PacientesApiIT extends IntegracionBase {

    @Autowired
    WebTestClient client;

    static ConsumidorKafkaDePrueba consumidor;

    /** Se crea cuando el contexto (y por tanto el topic con sus 3 particiones) ya existe. */
    @BeforeEach
    void consumidor() {
        if (consumidor == null) {
            consumidor = new ConsumidorKafkaDePrueba(KAFKA.getBootstrapServers(), "triaje.eventos");
        }
    }

    @AfterAll
    static void cerrar() {
        consumidor.close();
    }

    static Map<String, Object> cuerpo(int fc, int ps, int pd, int spo2, String temp, int dolor, int gcs, String queja) {
        return Map.of("nombreCompleto", "Paciente Prueba", "edad", 40, "frecuenciaCardiaca", fc, "presionSistolica", ps,
                "presionDiastolica", pd, "spo2", spo2, "temperatura", Double.parseDouble(temp), "dolor", dolor, "gcs", gcs,
                "quejaPrincipal", queja);
    }

    @ParameterizedTest(name = "{0} → {9}")
    @CsvSource({
            "E1, 130, 180, 110, 97, 36.8, 8, 15, Dolor torácico, CRITICO, 5",
            "E2, 95, 150, 95, 91, 37.0, 4, 15, Dificultad para respirar, URGENTE, 10",
            "E3, 88, 130, 85, 98, 38.2, 6, 15, Fiebre, URGENTE_2, 30",
            "E4, 72, 120, 80, 99, 36.5, 2, 15, Herida por cortar, NO_URGENTE, 60",
            "E5, 70, 115, 75, 99, 36.4, 0, 15, Renovación de recetario, NO_URGENTE_2, 120",
            "E6, 35, 80, 50, 85, 35.9, 0, 6, Inconsciente, CRITICO, 5",
    })
    void registraYClasificaPacientesDeReferencia(String caso, int fc, int ps, int pd, int spo2, String temp, int dolor, int gcs,
                                                 String queja, String nivel, int sla) {
        Map<String, Object> respuesta = client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(cuerpo(fc, ps, pd, spo2, temp, dolor, gcs, queja))
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().exists("Location")
                .expectHeader().exists("X-Correlation-Id")
                .expectBody(new org.springframework.core.ParameterizedTypeReference<Map<String, Object>>() { })
                .returnResult().getResponseBody();

        assertThat(respuesta).as(caso)
                .containsEntry("nivel", nivel)
                .containsEntry("slaMinutos", sla)
                .containsEntry("estado", "REGISTRADO")
                .containsKey("fechaRegistro");
        String id = respuesta.get("id").toString();
        assertThat(((Map<?, ?>) respuesta.get("flags")).get("escalado")).isEqualTo(false);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            var eventos = consumidor.dePaciente(id);
            assertThat(eventos).anyMatch(m -> m.tipo().equals("paciente_registrado"));
            var registrado = eventos.stream().filter(m -> m.tipo().equals("paciente_registrado")).findFirst().orElseThrow();
            assertThat(registrado.clave()).isEqualTo(id);
            assertThat(registrado.cuerpo().get("paciente").get("nivel").asText()).isEqualTo(nivel);
            assertThat(registrado.cuerpo().get("paciente").get("slaMinutos").asInt()).isEqualTo(sla);
            assertThat(registrado.headers()).containsEntry("tipo-evento", "paciente_registrado");
        });
    }

    String registrar(Map<String, Object> body) {
        return client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(Map.class)
                .returnResult().getResponseBody().get("id").toString();
    }

    @Test
    @DisplayName("valor fuera de rango → 400 con el campo inválido")
    void rechazaValoresFueraDeRango() {
        client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(cuerpo(300, 120, 80, 65, "36.5", 2, 15, "Fiebre"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Solicitud inválida")
                .jsonPath("$.correlationId").isNotEmpty()
                .jsonPath("$.errores[?(@.campo == 'frecuenciaCardiaca')].mensaje").isEqualTo("la frecuencia cardíaca máxima es 250 bpm")
                .jsonPath("$.errores[?(@.campo == 'spo2')].valorRechazado").isEqualTo(65);
    }

    @Test
    @DisplayName("diastólica ≥ sistólica → 400")
    void rechazaDiastolicaMayorQueSistolica() {
        client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(cuerpo(80, 100, 110, 98, "36.5", 2, 15, "Fiebre"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.errores[?(@.campo == 'presionDiastolica')].mensaje")
                .isEqualTo("la presión diastólica debe ser menor que la presión sistólica");
    }

    @Test
    @DisplayName("nombre corto y JSON malformado → 400")
    void rechazaNombreCortoYJsonInvalido() {
        client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("nombreCompleto", "Al", "edad", 30, "frecuenciaCardiaca", 80, "presionSistolica", 120,
                        "presionDiastolica", 80, "spo2", 98, "temperatura", 36.5, "dolor", 1, "gcs", 15, "quejaPrincipal", "Tos"))
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.errores[0].campo").isEqualTo("nombreCompleto");

        client.post().uri("/triage/pacientes")
                .header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"nombreCompleto\": ")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").isEqualTo("El cuerpo de la solicitud no es un JSON válido o contiene tipos incorrectos");
    }

    @Test
    @DisplayName("sin API key → 401; API key inválida → 401; health abierto")
    void seguridad() {
        client.get().uri("/triage/pacientes/" + java.util.UUID.randomUUID()).exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.detail").isEqualTo("Falta el header X-API-Key");
        client.get().uri("/triage/pacientes/" + java.util.UUID.randomUUID()).header("X-API-Key", "incorrecta").exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.detail").isEqualTo("API key inválida");
        client.get().uri("/actuator/health/readiness").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
        client.get().uri("/actuator/health/liveness").exchange().expectStatus().isOk();
        client.get().uri("/actuator/prometheus").exchange().expectStatus().isOk();
    }

    @Test
    @DisplayName("flujo REGISTRADO → EN_CONSULTA → ALTA con auditoría y eventos; ALTA → EN_CONSULTA → 409")
    void flujoDeEstados() {
        String id = registrar(cuerpo(72, 120, 80, 99, "36.5", 2, 15, "Herida por cortar"));

        client.patch().uri("/triage/pacientes/{id}/estado", id)
                .header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("estado", "EN_CONSULTA"))
                .exchange().expectStatus().isOk()
                .expectBody()
                .jsonPath("$.estado").isEqualTo("EN_CONSULTA")
                .jsonPath("$.fechaPrimeraConsulta").isNotEmpty();

        client.patch().uri("/triage/pacientes/{id}/estado", id)
                .header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("estado", "alta"))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.estado").isEqualTo("ALTA");

        client.patch().uri("/triage/pacientes/{id}/estado", id)
                .header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("estado", "EN_CONSULTA"))
                .exchange().expectStatus().isEqualTo(409)
                .expectBody()
                .jsonPath("$.title").isEqualTo("Transición de estado inválida")
                .jsonPath("$.detail").value(d -> assertThat(d.toString()).contains("ALTA → EN_CONSULTA"))
                .jsonPath("$.estadoActual").isEqualTo("ALTA")
                .jsonPath("$.transicionesPermitidas").isEmpty();

        client.patch().uri("/triage/pacientes/{id}/estado", id)
                .header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("estado", "DESCONOCIDO"))
                .exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").value(d -> assertThat(d.toString()).contains("no reconocido"));

        client.get().uri("/triage/pacientes/{id}", id).header("X-API-Key", API_KEY)
                .exchange().expectStatus().isOk()
                .expectBody()
                .jsonPath("$.estado").isEqualTo("ALTA")
                .jsonPath("$.tiempoEnEstadoActualSegundos").isNumber()
                .jsonPath("$.auditoria.length()").isEqualTo(3)
                .jsonPath("$.auditoria[0].tipoEvento").isEqualTo("paciente_registrado")
                .jsonPath("$.auditoria[0].estadoAnterior").doesNotExist()
                .jsonPath("$.auditoria[1].estadoAnterior").isEqualTo("REGISTRADO")
                .jsonPath("$.auditoria[1].estadoNuevo").isEqualTo("EN_CONSULTA")
                .jsonPath("$.auditoria[2].tipoEvento").isEqualTo("paciente_alta");

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(consumidor.dePaciente(id).stream().map(ConsumidorKafkaDePrueba.Mensaje::tipo))
                        .containsExactly("paciente_registrado", "paciente_en_consulta", "paciente_alta"));
    }

    @Test
    @DisplayName("alta directa REGISTRADO → ALTA y 404 para id inexistente")
    void altaDirectaYNoEncontrado() {
        String id = registrar(cuerpo(72, 120, 80, 99, "36.5", 2, 15, "Documentos"));
        client.patch().uri("/triage/pacientes/{id}/estado", id)
                .header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("estado", "ALTA"))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.nivel").isEqualTo("NO_URGENTE_2").jsonPath("$.estado").isEqualTo("ALTA");

        client.get().uri("/triage/pacientes/{id}", java.util.UUID.randomUUID()).header("X-API-Key", API_KEY)
                .exchange().expectStatus().isNotFound()
                .expectBody().jsonPath("$.title").isEqualTo("Recurso no encontrado");
    }
}
