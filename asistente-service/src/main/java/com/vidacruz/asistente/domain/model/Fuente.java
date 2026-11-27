package com.vidacruz.asistente.domain.model;

import java.util.Locale;

/** Cita obligatoria de una respuesta (RN-05). Se compara sin distinguir mayúsculas ni espacios sobrantes. */
public record Fuente(String protocolo, String seccion) {

    public Fuente normalizada() {
        return new Fuente(normalizar(protocolo), normalizar(seccion));
    }

    static String normalizar(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ");
    }
}
