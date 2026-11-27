package com.vidacruz.triage.domain.model;

/**
 * Niveles de triaje según RN-01. El orden de declaración es el orden de gravedad (1 = más grave).
 */
public enum NivelTriaje {
    CRITICO(1),
    URGENTE(2),
    URGENTE_2(3),
    NO_URGENTE(4),
    NO_URGENTE_2(5);

    private final int prioridad;

    NivelTriaje(int prioridad) {
        this.prioridad = prioridad;
    }

    public int prioridad() {
        return prioridad;
    }
}
