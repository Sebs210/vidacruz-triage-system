package com.vidacruz.triage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

@Import(RelojDePrueba.Config.class)
@DisplayName("RF-05 reporte de operación (SQL)")
class ReporteOperacionIT extends IntegracionBase {

    @Autowired WebTestClient client;
    @Autowired RelojDePrueba reloj;

    private String registrar(int fc, int ps, int spo2, String temp, int dolor, String queja) {
        return client.post().uri("/triage/pacientes").header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("nombreCompleto", "Paciente Reporte", "edad", 40, "frecuenciaCardiaca", fc, "presionSistolica", ps,
                        "presionDiastolica", 60, "spo2", spo2, "temperatura", Double.parseDouble(temp), "dolor", dolor, "gcs", 15,
                        "quejaPrincipal", queja))
                .exchange().expectStatus().isCreated().expectBody(Map.class).returnResult().getResponseBody().get("id").toString();
    }

    private void aConsulta(String id) {
        client.patch().uri("/triage/pacientes/{id}/estado", id).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("estado", "EN_CONSULTA")).exchange().expectStatus().isOk();
    }

    @Test
    void agrupaPorHoraConPromedioYP95() {
        // Ventana aislada en el pasado lejano para no mezclarse con otros tests
        Instant base = Instant.parse("2030-01-15T08:00:00Z");
        reloj.fijar(base);

        // Hora 08: 4 pacientes; 3 entran a consulta con esperas 10, 20 y 60 min; 1 queda sin consulta
        String a = registrar(130, 180, 97, "36.8", 8, "Dolor torácico");       // CRITICO
        String b = registrar(95, 150, 91, "37.0", 4, "Disnea");                // URGENTE
        String c = registrar(72, 120, 99, "36.5", 2, "Herida");                // NO_URGENTE
        registrar(70, 115, 99, "36.4", 0, "Vacunación");                       // NO_URGENTE_2, sin consulta
        reloj.fijar(base.plus(Duration.ofMinutes(10))); aConsulta(a);
        reloj.fijar(base.plus(Duration.ofMinutes(20))); aConsulta(b);
        reloj.fijar(base.plus(Duration.ofMinutes(60))); aConsulta(c);
        // Una segunda entrada a consulta no debe alterar la "primera" (ALTA no cuenta)
        // Hora 09: 1 paciente sin consulta
        reloj.fijar(base.plus(Duration.ofHours(1).plusMinutes(5)));
        registrar(88, 130, 98, "38.2", 6, "Fiebre");                           // URGENTE_2

        client.get().uri(u -> u.path("/triage/reportes/operacion")
                        .queryParam("desde", base.toString())
                        .queryParam("hasta", base.plus(Duration.ofHours(2)).toString()).build())
                .header("X-API-Key", API_KEY).exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.agrupadoPor").isEqualTo("hora")
                .jsonPath("$.filas.length()").isEqualTo(2)
                .jsonPath("$.filas[0].hora").isEqualTo("2030-01-15T08:00:00Z")
                .jsonPath("$.filas[0].totalRegistrados").isEqualTo(4)
                .jsonPath("$.filas[0].conteoPorNivel.CRITICO").isEqualTo(1)
                .jsonPath("$.filas[0].conteoPorNivel.URGENTE").isEqualTo(1)
                .jsonPath("$.filas[0].conteoPorNivel.URGENTE_2").isEqualTo(0)
                .jsonPath("$.filas[0].conteoPorNivel.NO_URGENTE").isEqualTo(1)
                .jsonPath("$.filas[0].conteoPorNivel.NO_URGENTE_2").isEqualTo(1)
                .jsonPath("$.filas[0].pacientesAtendidos").isEqualTo(3)
                .jsonPath("$.filas[0].esperaPromedioMin").value(v -> assertThat(((Number) v).doubleValue()).isCloseTo(30.0, within(0.01)))
                // p95 continuo de {10,20,60}: 20 + 0.9*(60-20) = 56
                .jsonPath("$.filas[0].esperaP95Min").value(v -> assertThat(((Number) v).doubleValue()).isCloseTo(56.0, within(0.01)))
                .jsonPath("$.filas[0].esperaMaximaMin").value(v -> assertThat(((Number) v).doubleValue()).isCloseTo(60.0, within(0.01)))
                .jsonPath("$.filas[0].rankingVolumen").isEqualTo(1)
                .jsonPath("$.filas[1].hora").isEqualTo("2030-01-15T09:00:00Z")
                .jsonPath("$.filas[1].totalRegistrados").isEqualTo(1)
                .jsonPath("$.filas[1].conteoPorNivel.URGENTE_2").isEqualTo(1)
                .jsonPath("$.filas[1].pacientesAtendidos").isEqualTo(0)
                .jsonPath("$.filas[1].esperaPromedioMin").doesNotExist()
                .jsonPath("$.filas[1].esperaP95Min").doesNotExist()
                .jsonPath("$.filas[1].rankingVolumen").isEqualTo(2);
    }

    @Test
    void validaElRango() {
        client.get().uri("/triage/reportes/operacion?desde=2030-01-01T00:00:00Z&hasta=2029-12-31T00:00:00Z")
                .header("X-API-Key", API_KEY).exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").isEqualTo("'desde' debe ser anterior a 'hasta'");
        client.get().uri("/triage/reportes/operacion?desde=2030-01-01T00:00:00Z&hasta=2030-03-01T00:00:00Z")
                .header("X-API-Key", API_KEY).exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").isEqualTo("El rango máximo del reporte es de 31 días");
        client.get().uri("/triage/reportes/operacion?desde=ayer&hasta=hoy")
                .header("X-API-Key", API_KEY).exchange()
                .expectStatus().isBadRequest();
        client.get().uri("/triage/reportes/operacion?desde=2030-01-01T00:00:00Z")
                .header("X-API-Key", API_KEY).exchange()
                .expectStatus().isBadRequest()
                .expectBody().jsonPath("$.detail").isEqualTo("Falta el parámetro obligatorio 'hasta'");
    }
}
