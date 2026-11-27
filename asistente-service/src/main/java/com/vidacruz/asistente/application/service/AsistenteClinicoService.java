package com.vidacruz.asistente.application.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.asistente.application.port.in.ConsultarProtocolosUseCase;
import com.vidacruz.asistente.application.port.out.GeneradorRespuestas;
import com.vidacruz.asistente.application.port.out.MetricasAsistente;
import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import com.vidacruz.asistente.application.port.out.RepositorioFragmentos;
import com.vidacruz.asistente.domain.exception.PreguntaInvalidaException;
import com.vidacruz.asistente.domain.model.FragmentoRelevante;
import com.vidacruz.asistente.domain.model.Fuente;
import com.vidacruz.asistente.domain.model.RespuestaAsistente;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * RAG con anti-alucinación (RN-05) en tres barreras:
 * <ol>
 *   <li><b>Recuperación con umbral</b>: si ningún fragmento del corpus supera la similitud mínima, se responde
 *       "no existe protocolo disponible" sin invocar al modelo.</li>
 *   <li><b>Prompt restringido</b>: el modelo solo puede responder con el contexto recibido y debe devolver JSON con
 *       {@code encontrado}, {@code respuesta} y {@code fuentes}.</li>
 *   <li><b>Validación de citas</b>: toda fuente citada se verifica contra los fragmentos realmente recuperados.
 *       Si el modelo no cita ninguna fuente válida, la respuesta se descarta y se devuelve el aviso.</li>
 * </ol>
 */
@Service
public class AsistenteClinicoService implements ConsultarProtocolosUseCase {

    private static final Logger log = LoggerFactory.getLogger(AsistenteClinicoService.class);

    static final String INSTRUCCIONES_SISTEMA = """
            Eres el asistente clínico interno de VidaCruz para personal médico de urgencias.
            Reglas estrictas:
            1. Responde ÚNICAMENTE con información contenida en los fragmentos de protocolo que recibes como CONTEXTO.
            2. Está prohibido usar conocimiento propio, inventar dosis, criterios, medicamentos o recomendaciones.
            3. Si el contexto no responde la pregunta, devuelve "encontrado": false y deja "respuesta" y "fuentes" vacíos.
            4. Cita cada protocolo y sección que uses, copiando exactamente los valores "protocolo" y "seccion" del contexto.
            5. Responde en español, de forma breve y clínica.
            6. Devuelve EXCLUSIVAMENTE un objeto JSON con esta forma, sin texto adicional ni bloques de código:
               {"encontrado": true|false, "respuesta": "...", "fuentes": [{"protocolo": "PROTO-XXX", "seccion": "..."}]}
            """;

    private final ProveedorEmbeddings embeddings;
    private final RepositorioFragmentos fragmentos;
    private final GeneradorRespuestas generador;
    private final MetricasAsistente metricas;
    private final RagProperties properties;
    private final ObjectMapper objectMapper;

    public AsistenteClinicoService(ProveedorEmbeddings embeddings,
                                   RepositorioFragmentos fragmentos,
                                   GeneradorRespuestas generador,
                                   MetricasAsistente metricas,
                                   RagProperties properties,
                                   ObjectMapper objectMapper) {
        this.embeddings = embeddings;
        this.fragmentos = fragmentos;
        this.generador = generador;
        this.metricas = metricas;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<RespuestaAsistente> consultar(String pregunta) {
        return Mono.fromSupplier(() -> validar(pregunta))
                .flatMap(embeddings::embed)
                .flatMapMany(vector -> fragmentos.buscarSimilares(vector, properties.maximoFragmentos(), properties.similitudMinima()))
                .collectList()
                .flatMap(relevantes -> {
                    metricas.fragmentosRecuperados(relevantes.size());
                    if (relevantes.isEmpty()) {
                        log.info("Sin fragmentos relevantes (umbral {}): se responde sin protocolo", properties.similitudMinima());
                        metricas.consulta(MetricasAsistente.Resultado.SIN_PROTOCOLO);
                        return Mono.just(RespuestaAsistente.sinProtocolo());
                    }
                    return generador.generar(INSTRUCCIONES_SISTEMA, construirMensaje(pregunta, relevantes))
                            .map(salida -> validarRespuesta(salida, relevantes));
                })
                .doOnError(e -> metricas.consulta(MetricasAsistente.Resultado.DEGRADADO));
    }

    private String validar(String pregunta) {
        if (pregunta == null || pregunta.isBlank()) {
            throw new PreguntaInvalidaException("La pregunta es obligatoria");
        }
        String limpia = pregunta.trim();
        if (limpia.length() < properties.longitudMinima()) {
            throw new PreguntaInvalidaException("La pregunta debe tener al menos " + properties.longitudMinima() + " caracteres");
        }
        if (limpia.length() > properties.longitudMaxima()) {
            throw new PreguntaInvalidaException("La pregunta no puede superar " + properties.longitudMaxima() + " caracteres");
        }
        return limpia;
    }

    static String construirMensaje(String pregunta, List<FragmentoRelevante> relevantes) {
        StringBuilder sb = new StringBuilder("CONTEXTO (fragmentos del corpus oficial):\n");
        int i = 1;
        for (FragmentoRelevante r : relevantes) {
            var f = r.fragmento();
            sb.append("[").append(i++).append("] protocolo=\"").append(f.protocolo())
                    .append("\" titulo=\"").append(f.titulo())
                    .append("\" seccion=\"").append(f.seccion()).append("\"\n")
                    .append(f.contenido()).append("\n\n");
        }
        sb.append("PREGUNTA: ").append(pregunta);
        return sb.toString();
    }

    /** Barrera 3: parsea el JSON del modelo y acepta solo citas que existan entre los fragmentos recuperados. */
    RespuestaAsistente validarRespuesta(String salidaModelo, List<FragmentoRelevante> relevantes) {
        JsonNode json;
        try {
            json = objectMapper.readTree(limpiarJson(salidaModelo));
        } catch (Exception e) {
            log.warn("El modelo no devolvió JSON válido; se responde sin protocolo. Salida: {}", recortar(salidaModelo));
            metricas.consulta(MetricasAsistente.Resultado.FUENTES_INVALIDAS);
            return RespuestaAsistente.sinProtocolo();
        }

        boolean encontrado = json.path("encontrado").asBoolean(false);
        String respuesta = json.path("respuesta").asText("").trim();
        if (!encontrado || respuesta.isEmpty()) {
            metricas.consulta(MetricasAsistente.Resultado.SIN_PROTOCOLO);
            return RespuestaAsistente.sinProtocolo();
        }

        Set<Fuente> permitidas = new LinkedHashSet<>();
        relevantes.forEach(r -> permitidas.add(r.fragmento().fuente().normalizada()));

        List<Fuente> validas = new ArrayList<>();
        List<Fuente> invalidas = new ArrayList<>();
        for (JsonNode nodo : json.path("fuentes")) {
            Fuente citada = new Fuente(nodo.path("protocolo").asText(""), nodo.path("seccion").asText(""));
            Fuente normalizada = citada.normalizada();
            if (permitidas.contains(normalizada)) {
                relevantes.stream()
                        .map(r -> r.fragmento().fuente())
                        .filter(f -> f.normalizada().equals(normalizada))
                        .findFirst()
                        .ifPresent(f -> {
                            if (!validas.contains(f)) {
                                validas.add(f);
                            }
                        });
            } else {
                invalidas.add(citada);
            }
        }

        if (validas.isEmpty()) {
            log.warn("El modelo no citó ninguna fuente válida del corpus (citas inválidas: {}); respuesta descartada", invalidas);
            metricas.consulta(MetricasAsistente.Resultado.FUENTES_INVALIDAS);
            return RespuestaAsistente.sinProtocolo();
        }
        if (!invalidas.isEmpty()) {
            log.warn("Se descartaron citas inexistentes en el corpus: {}", invalidas);
        }
        metricas.consulta(MetricasAsistente.Resultado.CON_PROTOCOLO);
        return RespuestaAsistente.conProtocolo(respuesta, validas);
    }

    private static String limpiarJson(String s) {
        String t = s == null ? "" : s.trim();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        }
        int inicio = t.indexOf('{');
        int fin = t.lastIndexOf('}');
        return (inicio >= 0 && fin > inicio) ? t.substring(inicio, fin + 1) : t;
    }

    private static String recortar(String s) {
        if (s == null) {
            return "null";
        }
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
