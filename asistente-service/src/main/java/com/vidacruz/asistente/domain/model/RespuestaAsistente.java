package com.vidacruz.asistente.domain.model;

import java.util.List;

/**
 * Respuesta del asistente. Invariante (RN-05): si {@code tipo == CON_PROTOCOLO} hay al menos una fuente válida del corpus;
 * si {@code tipo == SIN_PROTOCOLO} la respuesta es exclusivamente el aviso y no hay fuentes ni contenido clínico.
 */
public record RespuestaAsistente(Tipo tipo, String respuesta, List<Fuente> fuentes) {

    public enum Tipo { CON_PROTOCOLO, SIN_PROTOCOLO }

    public static final String AVISO_SIN_PROTOCOLO =
            "No existe un protocolo disponible en el corpus oficial de VidaCruz para esta consulta. "
            + "No se genera contenido clínico sin respaldo documental.";

    public static RespuestaAsistente sinProtocolo() {
        return new RespuestaAsistente(Tipo.SIN_PROTOCOLO, AVISO_SIN_PROTOCOLO, List.of());
    }

    public static RespuestaAsistente conProtocolo(String respuesta, List<Fuente> fuentes) {
        if (fuentes == null || fuentes.isEmpty()) {
            throw new IllegalArgumentException("Una respuesta con contenido clínico exige al menos una fuente válida");
        }
        return new RespuestaAsistente(Tipo.CON_PROTOCOLO, respuesta, List.copyOf(fuentes));
    }
}
