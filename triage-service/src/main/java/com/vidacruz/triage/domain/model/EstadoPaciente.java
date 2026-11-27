package com.vidacruz.triage.domain.model;

import java.util.EnumSet;
import java.util.Set;

/**
 * Máquina de estados clínicos (RF-02).
 * Transiciones válidas: REGISTRADO → EN_CONSULTA, REGISTRADO → ALTA, EN_CONSULTA → ALTA.
 */
public enum EstadoPaciente {
    REGISTRADO,
    EN_CONSULTA,
    ALTA;

    private Set<EstadoPaciente> transicionesPermitidas;

    static {
        REGISTRADO.transicionesPermitidas = EnumSet.of(EN_CONSULTA, ALTA);
        EN_CONSULTA.transicionesPermitidas = EnumSet.of(ALTA);
        ALTA.transicionesPermitidas = EnumSet.noneOf(EstadoPaciente.class);
    }

    public boolean puedeTransicionarA(EstadoPaciente destino) {
        return transicionesPermitidas.contains(destino);
    }

    public Set<EstadoPaciente> transicionesPermitidas() {
        return transicionesPermitidas;
    }

    /** Un paciente solo es candidato a escalamiento mientras espera consulta (RN-03). */
    public boolean esEscalable() {
        return this == REGISTRADO;
    }
}
