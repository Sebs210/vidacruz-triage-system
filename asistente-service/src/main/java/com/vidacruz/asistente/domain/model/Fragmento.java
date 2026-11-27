package com.vidacruz.asistente.domain.model;

import java.util.UUID;

/**
 * Unidad de recuperación del RAG: una sección de un protocolo clínico del corpus oficial.
 *
 * @param protocolo código del protocolo (p. ej. PROTO-001)
 * @param titulo    título del protocolo
 * @param seccion   nombre de la sección (p. ej. "Medidas iniciales")
 * @param contenido texto de la sección
 */
public record Fragmento(UUID id, String protocolo, String titulo, String seccion, String contenido) {

    public Fuente fuente() {
        return new Fuente(protocolo, seccion);
    }

    /** Texto que se vectoriza: incluye título y sección para que la similitud capture el tema. */
    public String textoParaEmbedding() {
        return protocolo + " — " + titulo + "\n" + seccion + ": " + contenido;
    }
}
