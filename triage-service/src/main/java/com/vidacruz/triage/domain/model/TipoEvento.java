package com.vidacruz.triage.domain.model;

/**
 * Tipos de evento publicados en el topic {@code triaje.eventos} y registrados en auditoría (RN-04).
 */
public enum TipoEvento {
    PACIENTE_REGISTRADO("paciente_registrado"),
    PACIENTE_EN_CONSULTA("paciente_en_consulta"),
    PACIENTE_ALTA("paciente_alta"),
    PACIENTE_ESCALADO("paciente_escalado");

    private final String nombre;

    TipoEvento(String nombre) {
        this.nombre = nombre;
    }

    /** Nombre canónico del evento tal como viaja en Kafka. */
    public String nombre() {
        return nombre;
    }

    public static TipoEvento paraTransicion(EstadoPaciente nuevoEstado) {
        return switch (nuevoEstado) {
            case REGISTRADO -> PACIENTE_REGISTRADO;
            case EN_CONSULTA -> PACIENTE_EN_CONSULTA;
            case ALTA -> PACIENTE_ALTA;
        };
    }
}
