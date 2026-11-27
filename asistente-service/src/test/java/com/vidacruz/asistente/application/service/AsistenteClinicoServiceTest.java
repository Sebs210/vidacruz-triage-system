package com.vidacruz.asistente.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.asistente.application.port.out.GeneradorRespuestas;
import com.vidacruz.asistente.application.port.out.MetricasAsistente;
import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import com.vidacruz.asistente.application.port.out.RepositorioFragmentos;
import com.vidacruz.asistente.domain.exception.LlmNoDisponibleException;
import com.vidacruz.asistente.domain.exception.PreguntaInvalidaException;
import com.vidacruz.asistente.domain.model.Fragmento;
import com.vidacruz.asistente.domain.model.FragmentoRelevante;
import com.vidacruz.asistente.domain.model.Fuente;
import com.vidacruz.asistente.domain.model.RespuestaAsistente;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("RN-05 anti-alucinación del asistente")
class AsistenteClinicoServiceTest {

    static final Fragmento MEDIDAS = new Fragmento(UUID.randomUUID(), "PROTO-001", "Crisis Hipertensiva, manejo inicial",
            "Medidas iniciales", "Reconfirmar la presión tras 5 minutos de reposo. No reducir más de un 25% en la primera hora.");
    static final Fragmento CONTRA = new Fragmento(UUID.randomUUID(), "PROTO-001", "Crisis Hipertensiva, manejo inicial",
            "Contraindicaciones", "Nifedipino sublingual.");

    ProveedorEmbeddings embeddings = mock(ProveedorEmbeddings.class);
    RepositorioFragmentos fragmentos = mock(RepositorioFragmentos.class);
    GeneradorRespuestas generador = mock(GeneradorRespuestas.class);
    MetricasAsistente metricas = mock(MetricasAsistente.class);
    AsistenteClinicoService service;

    @BeforeEach
    void setUp() {
        service = new AsistenteClinicoService(embeddings, fragmentos, generador, metricas,
                new RagProperties(4, 0.45, 5, 500), new ObjectMapper());
        when(embeddings.embed(anyString())).thenReturn(Mono.just(new float[]{1f, 0f}));
    }

    private void conFragmentos(Fragmento... fs) {
        when(fragmentos.buscarSimilares(any(), anyInt(), anyDouble()))
                .thenReturn(Flux.fromArray(fs).map(f -> new FragmentoRelevante(f, 0.8)));
    }

    @Test
    @DisplayName("respuesta sustentada: cita válida del corpus → CON_PROTOCOLO con fuentes")
    void respuestaConFuenteValida() {
        conFragmentos(MEDIDAS, CONTRA);
        when(generador.generar(anyString(), contains("crisis hipertensiva"))).thenReturn(Mono.just("""
                {"encontrado": true, "respuesta": "Reconfirmar la presión tras 5 minutos de reposo y no reducirla más de un 25% en la primera hora.",
                 "fuentes": [{"protocolo": "proto-001", "seccion": "medidas iniciales"}]}
                """));

        StepVerifier.create(service.consultar("¿Cuáles son las medidas iniciales ante una crisis hipertensiva?"))
                .assertNext(r -> {
                    assertThat(r.tipo()).isEqualTo(RespuestaAsistente.Tipo.CON_PROTOCOLO);
                    assertThat(r.respuesta()).contains("5 minutos de reposo");
                    // la cita se devuelve con la grafía canónica del corpus
                    assertThat(r.fuentes()).containsExactly(new Fuente("PROTO-001", "Medidas iniciales"));
                })
                .verifyComplete();
        verify(metricas).consulta(MetricasAsistente.Resultado.CON_PROTOCOLO);
    }

    @Test
    @DisplayName("barrera 1: sin fragmentos relevantes → aviso sin protocolo y NO se invoca al modelo")
    void sinCoincidenciaNoLlamaAlModelo() {
        when(fragmentos.buscarSimilares(any(), anyInt(), anyDouble())).thenReturn(Flux.empty());

        StepVerifier.create(service.consultar("¿Cuál es el tratamiento de primera línea para la diabetes tipo 2?"))
                .assertNext(r -> {
                    assertThat(r.tipo()).isEqualTo(RespuestaAsistente.Tipo.SIN_PROTOCOLO);
                    assertThat(r.respuesta()).isEqualTo(RespuestaAsistente.AVISO_SIN_PROTOCOLO);
                    assertThat(r.fuentes()).isEmpty();
                })
                .verifyComplete();
        verify(generador, never()).generar(anyString(), anyString());
        verify(metricas).consulta(MetricasAsistente.Resultado.SIN_PROTOCOLO);
    }

    @Test
    @DisplayName("barrera 3: el modelo cita una fuente inexistente → respuesta inválida, se devuelve el aviso")
    void fuenteInventadaInvalidaLaRespuesta() {
        conFragmentos(MEDIDAS);
        when(generador.generar(anyString(), anyString())).thenReturn(Mono.just("""
                {"encontrado": true, "respuesta": "Metformina 500 mg cada 12 horas.",
                 "fuentes": [{"protocolo": "PROTO-999", "seccion": "Tratamiento"}]}
                """));

        StepVerifier.create(service.consultar("¿Cuál es el tratamiento de la diabetes tipo 2?"))
                .assertNext(r -> {
                    assertThat(r.tipo()).isEqualTo(RespuestaAsistente.Tipo.SIN_PROTOCOLO);
                    assertThat(r.respuesta()).doesNotContain("Metformina");
                    assertThat(r.fuentes()).isEmpty();
                })
                .verifyComplete();
        verify(metricas).consulta(MetricasAsistente.Resultado.FUENTES_INVALIDAS);
    }

    @Test
    @DisplayName("barrera 3: se conservan solo las citas válidas cuando el modelo mezcla reales e inventadas")
    void filtraCitasInvalidasYConservaLasValidas() {
        conFragmentos(MEDIDAS, CONTRA);
        when(generador.generar(anyString(), anyString())).thenReturn(Mono.just("""
                ```json
                {"encontrado": true, "respuesta": "Evitar nifedipino sublingual.",
                 "fuentes": [{"protocolo": "PROTO-001", "seccion": "Contraindicaciones"}, {"protocolo": "PROTO-001", "seccion": "Dosis"},
                             {"protocolo": "PROTO-001", "seccion": "Contraindicaciones"}]}
                ```
                """));

        StepVerifier.create(service.consultar("¿Qué está contraindicado en crisis hipertensiva?"))
                .assertNext(r -> assertThat(r.fuentes()).containsExactly(new Fuente("PROTO-001", "Contraindicaciones")))
                .verifyComplete();
    }

    @Test
    @DisplayName("barrera 2: el modelo declara que el contexto no responde → aviso sin contenido clínico")
    void modeloDeclaraNoEncontrado() {
        conFragmentos(MEDIDAS);
        when(generador.generar(anyString(), anyString())).thenReturn(Mono.just(
                "{\"encontrado\": false, \"respuesta\": \"\", \"fuentes\": []}"));

        StepVerifier.create(service.consultar("¿Dosis de insulina en cetoacidosis?"))
                .assertNext(r -> assertThat(r.tipo()).isEqualTo(RespuestaAsistente.Tipo.SIN_PROTOCOLO))
                .verifyComplete();
    }

    @Test
    @DisplayName("salida no JSON del modelo → se descarta, nunca se devuelve texto libre")
    void salidaNoJson() {
        conFragmentos(MEDIDAS);
        when(generador.generar(anyString(), anyString())).thenReturn(Mono.just("Claro, aquí tienes: reconfirmar la presión..."));

        StepVerifier.create(service.consultar("¿Medidas iniciales en crisis hipertensiva?"))
                .assertNext(r -> {
                    assertThat(r.tipo()).isEqualTo(RespuestaAsistente.Tipo.SIN_PROTOCOLO);
                    assertThat(r.respuesta()).doesNotContain("reconfirmar");
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("fallo del proveedor → LlmNoDisponibleException (modo degradado) y métrica DEGRADADO")
    void falloDelProveedor() {
        conFragmentos(MEDIDAS);
        when(generador.generar(anyString(), anyString()))
                .thenReturn(Mono.error(new LlmNoDisponibleException("timeout", new RuntimeException(), false)));

        StepVerifier.create(service.consultar("¿Medidas iniciales en crisis hipertensiva?"))
                .expectError(LlmNoDisponibleException.class)
                .verify();
        verify(metricas).consulta(MetricasAsistente.Resultado.DEGRADADO);
    }

    @Test
    void validaLaPregunta() {
        StepVerifier.create(service.consultar("   ")).expectError(PreguntaInvalidaException.class).verify();
        StepVerifier.create(service.consultar("hola")).expectError(PreguntaInvalidaException.class).verify();
        StepVerifier.create(service.consultar("x".repeat(501))).expectError(PreguntaInvalidaException.class).verify();
        verify(embeddings, never()).embed(anyString());
    }

    @Test
    void elPromptIncluyeLosFragmentosConSusCitas() {
        String mensaje = AsistenteClinicoService.construirMensaje("¿pregunta?", List.of(new FragmentoRelevante(MEDIDAS, 0.9)));
        assertThat(mensaje).contains("protocolo=\"PROTO-001\"").contains("seccion=\"Medidas iniciales\"")
                .contains(MEDIDAS.contenido()).endsWith("PREGUNTA: ¿pregunta?");
        assertThat(AsistenteClinicoService.INSTRUCCIONES_SISTEMA).contains("ÚNICAMENTE").contains("\"encontrado\"");
    }
}
