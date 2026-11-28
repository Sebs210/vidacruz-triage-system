package com.vidacruz.triage;

import com.vidacruz.triage.application.port.out.AuditoriaRepository;
import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import com.vidacruz.triage.application.port.out.PacienteRepository;
import com.vidacruz.triage.application.service.EscalamientoService;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.domain.model.TipoEvento;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Import({RelojDePrueba.Config.class, EscalamientoIT.NotificadorEspia.class})
@DisplayName("RF-03 / RN-03 / RF-06 escalamiento por SLA")
class EscalamientoIT extends IntegracionBase {

    @TestConfiguration
    static class NotificadorEspia {
        final List<AlertaEscalamiento> notificadas = new CopyOnWriteArrayList<>();

        @Bean
        @Primary
        NotificadorAlertas notificadorAlertasEspia() {
            return alerta -> {
                notificadas.add(alerta);
                return Mono.just(true);
            };
        }
    }

    @Autowired WebTestClient client;
    @Autowired RelojDePrueba reloj;
    @Autowired EscalamientoService escalamiento;
    @Autowired PacienteRepository pacientes;
    @Autowired AuditoriaRepository auditoria;
    @Autowired NotificadorEspia espia;
    @Autowired DatabaseClient db;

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

    private String registrarCritico() {
        return client.post().uri("/triage/pacientes").header("X-API-Key", API_KEY).contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("nombreCompleto", "Paciente Crítico", "edad", 55, "frecuenciaCardiaca", 130, "presionSistolica", 180,
                        "presionDiastolica", 110, "spo2", 97, "temperatura", 36.8, "dolor", 8, "gcs", 15, "quejaPrincipal", "Dolor torácico"))
                .exchange().expectStatus().isCreated()
                .expectBody(Map.class).returnResult().getResponseBody().get("id").toString();
    }

    @Test
    @DisplayName("el monitor escala al superar el SLA, una sola vez, con auditoría, evento y alerta")
    void escalaUnaSolaVez() {
        String id = registrarCritico(); // SLA 5 min

        // Antes de vencer el SLA no pasa nada
        reloj.avanzar(Duration.ofMinutes(4));
        StepVerifier.create(escalamiento.escalarPacientesVencidos()).expectNextCount(0).verifyComplete();

        // Vence el SLA: el monitor de fondo (intervalo 200ms) lo escala solo
        reloj.avanzar(Duration.ofMinutes(2));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                client.get().uri("/triage/pacientes/{id}", id).header("X-API-Key", API_KEY).exchange()
                        .expectBody()
                        .jsonPath("$.flags.escalado").isEqualTo(true)
                        .jsonPath("$.flags.slaVencido").isEqualTo(true)
                        .jsonPath("$.estado").isEqualTo("REGISTRADO")
                        .jsonPath("$.fechaEscalado").isNotEmpty());

        // Idempotencia (RN-03): nuevas pasadas, explícitas y del monitor, no vuelven a escalarlo
        StepVerifier.create(escalamiento.escalarPacientesVencidos().filter(p -> p.id().equals(UUID.fromString(id))))
                .expectNextCount(0).verifyComplete();
        StepVerifier.create(escalamiento.escalar(UUID.fromString(id), reloj.instant())).expectNextCount(0).verifyComplete();

        var registros = auditoria.buscarPorPaciente(UUID.fromString(id)).collectList().block();
        assertThat(registros).filteredOn(r -> r.tipoEvento() == TipoEvento.PACIENTE_ESCALADO).hasSize(1);
        assertThat(registros.stream().filter(r -> r.tipoEvento() == TipoEvento.PACIENTE_ESCALADO).findFirst().orElseThrow())
                .satisfies(r -> {
                    assertThat(r.estadoAnterior()).isEqualTo(EstadoPaciente.REGISTRADO);
                    assertThat(r.estadoNuevo()).isEqualTo(EstadoPaciente.REGISTRADO);
                    assertThat(r.detalle()).contains("SLA de 5 min superado");
                });

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(consumidor.dePaciente(id)).filteredOn(m -> m.tipo().equals("paciente_escalado")).hasSize(1));
        // esperar un poco más y confirmar que sigue habiendo un único evento de escalamiento
        await().pollDelay(Duration.ofSeconds(1)).atMost(Duration.ofSeconds(3)).untilAsserted(() ->
                assertThat(consumidor.dePaciente(id)).filteredOn(m -> m.tipo().equals("paciente_escalado")).hasSize(1));

        // La entrega de la alerta ocurre tras el commit del escalamiento (asíncrona): esperar a que llegue
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(espia.notificadas).filteredOn(a -> a.pacienteId().equals(UUID.fromString(id))).hasSize(1)
                        .first().satisfies(a -> {
                            assertThat(a.minutosEsperando()).isEqualTo(6);
                            assertThat(a.slaMinutos()).isEqualTo(5);
                        }));

        // RF-06: la alerta queda en la bandeja del equipo médico y se puede atender (idempotente)
        Map alerta = await().atMost(Duration.ofSeconds(10)).until(() -> {
            List<Map> pendientes = client.get().uri("/triage/alertas/pendientes").header("X-API-Key", API_KEY).exchange()
                    .expectStatus().isOk().expectBodyList(Map.class).returnResult().getResponseBody();
            return pendientes.stream().filter(a -> a.get("pacienteId").equals(id)).findFirst().orElse(null);
        }, a -> a != null && "ENTREGADA".equals(a.get("estadoEntrega")));

        client.post().uri("/triage/alertas/{id}/atender", alerta.get("id")).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("atendidaPor", "dra.gomez"))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.atendidaPor").isEqualTo("dra.gomez").jsonPath("$.atendidaEn").isNotEmpty();
        client.post().uri("/triage/alertas/{id}/atender", alerta.get("id")).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("atendidaPor", "otro"))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.atendidaPor").isEqualTo("dra.gomez");

        // el paciente escalado sigue pudiendo pasar a consulta y conserva el flag
        client.patch().uri("/triage/pacientes/{id}/estado", id).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("estado", "EN_CONSULTA"))
                .exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.flags.escalado").isEqualTo(true).jsonPath("$.estado").isEqualTo("EN_CONSULTA");
    }

    @Test
    @DisplayName("un paciente EN_CONSULTA o ALTA nunca se escala aunque su SLA haya vencido")
    void noEscalaPacientesEnConsultaNiAlta() {
        String enConsulta = registrarCritico();
        String alta = registrarCritico();
        client.patch().uri("/triage/pacientes/{id}/estado", enConsulta).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("estado", "EN_CONSULTA")).exchange().expectStatus().isOk();
        client.patch().uri("/triage/pacientes/{id}/estado", alta).header("X-API-Key", API_KEY)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("estado", "ALTA")).exchange().expectStatus().isOk();

        reloj.avanzar(Duration.ofHours(3));

        StepVerifier.create(escalamiento.escalar(UUID.fromString(enConsulta), reloj.instant())).expectNextCount(0).verifyComplete();
        StepVerifier.create(escalamiento.escalar(UUID.fromString(alta), reloj.instant())).expectNextCount(0).verifyComplete();

        for (String id : List.of(enConsulta, alta)) {
            client.get().uri("/triage/pacientes/{id}", id).header("X-API-Key", API_KEY).exchange()
                    .expectBody().jsonPath("$.flags.escalado").isEqualTo(false);
            assertThat(auditoria.buscarPorPaciente(UUID.fromString(id)).collectList().block())
                    .noneMatch(r -> r.tipoEvento() == TipoEvento.PACIENTE_ESCALADO);
        }
    }

    @Test
    @DisplayName("RN-04: la auditoría no puede borrarse ni modificarse, ni siquiera desde la base de datos")
    void auditoriaInmutable() {
        String id = registrarCritico();
        UUID pacienteId = UUID.fromString(id);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(auditoria.buscarPorPaciente(pacienteId).collectList().block()).isNotEmpty());

        StepVerifier.create(db.sql("DELETE FROM auditoria_clinica WHERE paciente_id = :id").bind("id", pacienteId).fetch().rowsUpdated())
                .expectErrorSatisfies(e -> assertThat(e.getMessage()).contains("inmutable"))
                .verify();
        StepVerifier.create(db.sql("UPDATE auditoria_clinica SET detalle = 'x' WHERE paciente_id = :id").bind("id", pacienteId).fetch().rowsUpdated())
                .expectErrorSatisfies(e -> assertThat(e.getMessage()).contains("inmutable"))
                .verify();

        assertThat(auditoria.buscarPorPaciente(pacienteId).collectList().block()).isNotEmpty();
        // y no existe ningún endpoint DELETE en la API
        client.delete().uri("/triage/pacientes/{id}", id).header("X-API-Key", API_KEY).exchange()
                .expectStatus().isEqualTo(405);
    }
}
