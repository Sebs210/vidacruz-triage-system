package com.vidacruz.asistente.infrastructure.corpus;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidacruz.asistente.application.port.out.CorpusProtocolos;
import com.vidacruz.asistente.domain.model.Fragmento;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Carga el corpus desde {@code classpath:protocolos/corpus.json} (o la ruta configurada en {@code asistente.corpus.ubicacion})
 * una sola vez al arrancar. Los ids de fragmento son deterministas (UUID v3 de protocolo+sección).
 */
@Component
class CorpusJsonAdapter implements CorpusProtocolos {

    private final List<Fragmento> fragmentos;
    private final String checksum;

    CorpusJsonAdapter(ObjectMapper objectMapper, @Value("${asistente.corpus.ubicacion:classpath:protocolos/corpus.json}") Resource recurso) {
        try (InputStream in = recurso.getInputStream()) {
            byte[] bytes = in.readAllBytes();
            this.checksum = sha256(bytes);
            this.fragmentos = parsear(objectMapper.readTree(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException("No se pudo leer el corpus de protocolos: " + recurso, e);
        }
        if (fragmentos.isEmpty()) {
            throw new IllegalStateException("El corpus de protocolos está vacío: " + recurso);
        }
    }

    private static List<Fragmento> parsear(JsonNode raiz) {
        List<Fragmento> resultado = new ArrayList<>();
        for (JsonNode protocolo : raiz.path("protocolos")) {
            String id = protocolo.path("id").asText();
            String titulo = protocolo.path("titulo").asText();
            if (id.isBlank() || titulo.isBlank()) {
                throw new IllegalStateException("Protocolo sin id o título en el corpus");
            }
            for (JsonNode seccion : protocolo.path("secciones")) {
                String nombre = seccion.path("nombre").asText();
                String contenido = seccion.path("contenido").asText();
                if (nombre.isBlank() || contenido.isBlank()) {
                    throw new IllegalStateException("Sección incompleta en " + id);
                }
                UUID fragmentoId = UUID.nameUUIDFromBytes((id + "|" + nombre).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                resultado.add(new Fragmento(fragmentoId, id, titulo, nombre, contenido));
            }
        }
        return List.copyOf(resultado);
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public List<Fragmento> fragmentos() {
        return fragmentos;
    }

    @Override
    public String checksum() {
        return checksum;
    }
}
