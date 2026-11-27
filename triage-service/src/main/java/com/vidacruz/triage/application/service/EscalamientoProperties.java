package com.vidacruz.triage.application.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * Parámetros del monitor de SLA (RF-03). Configurables por propiedades/variables de entorno para poder
 * probar el escalamiento sin esperar decenas de minutos.
 *
 * @param intervalo   cada cuánto se evalúan los pacientes activos
 * @param tamanoLote  máximo de pacientes a escalar por pasada
 * @param habilitado  permite apagar el monitor (p. ej. en tests)
 */
@ConfigurationProperties(prefix = "triage.escalamiento")
public record EscalamientoProperties(
        @DefaultValue("30s") Duration intervalo,
        @DefaultValue("100") int tamanoLote,
        @DefaultValue("true") boolean habilitado) {
}
