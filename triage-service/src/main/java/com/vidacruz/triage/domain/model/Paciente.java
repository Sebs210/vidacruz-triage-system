package com.vidacruz.triage.domain.model;

import com.vidacruz.triage.domain.exception.TransicionInvalidaException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Agregado raíz del triaje. Inmutable: cada cambio devuelve una nueva instancia.
 */
public record Paciente(
        UUID id,
        String nombreCompleto,
        int edad,
        SignosVitales signosVitales,
        String quejaPrincipal,
        NivelTriaje nivel,
        int slaMinutos,
        EstadoPaciente estado,
        boolean escalado,
        Instant fechaRegistro,
        Instant fechaEstadoActual,
        Instant fechaPrimeraConsulta,
        Instant fechaEscalado) {

    public static Paciente registrar(UUID id,
                                     String nombreCompleto,
                                     int edad,
                                     SignosVitales signosVitales,
                                     String quejaPrincipal,
                                     NivelTriaje nivel,
                                     int slaMinutos,
                                     Instant ahora) {
        return new Paciente(id, nombreCompleto, edad, signosVitales, quejaPrincipal, nivel, slaMinutos,
                EstadoPaciente.REGISTRADO, false, ahora, ahora, null, null);
    }

    /**
     * Aplica una transición de estado (RF-02). Lanza {@link TransicionInvalidaException} si no está permitida.
     */
    public Paciente transicionarA(EstadoPaciente nuevoEstado, Instant ahora) {
        if (!estado.puedeTransicionarA(nuevoEstado)) {
            throw new TransicionInvalidaException(id, estado, nuevoEstado);
        }
        Instant primeraConsulta = fechaPrimeraConsulta;
        if (nuevoEstado == EstadoPaciente.EN_CONSULTA && primeraConsulta == null) {
            primeraConsulta = ahora;
        }
        return new Paciente(id, nombreCompleto, edad, signosVitales, quejaPrincipal, nivel, slaMinutos,
                nuevoEstado, escalado, fechaRegistro, ahora, primeraConsulta, fechaEscalado);
    }

    /** Instante límite del SLA (RN-02): registro + SLA del nivel. */
    public Instant limiteSla() {
        return fechaRegistro.plus(Duration.ofMinutes(slaMinutos));
    }

    public boolean superoSla(Instant ahora) {
        return !ahora.isBefore(limiteSla());
    }

    public boolean esCandidatoAEscalamiento(Instant ahora) {
        return estado.esEscalable() && !escalado && superoSla(ahora);
    }

    public Duration tiempoEnEstadoActual(Instant ahora) {
        return Duration.between(fechaEstadoActual, ahora);
    }

    public Paciente conEscalado(Instant ahora) {
        return new Paciente(id, nombreCompleto, edad, signosVitales, quejaPrincipal, nivel, slaMinutos,
                estado, true, fechaRegistro, fechaEstadoActual, fechaPrimeraConsulta, ahora);
    }
}
