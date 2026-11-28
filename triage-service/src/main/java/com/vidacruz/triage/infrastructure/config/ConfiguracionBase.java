package com.vidacruz.triage.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneOffset;

@Configuration
class ConfiguracionBase {

    /**
     * Reloj inyectable (los tests fijan el tiempo para probar SLA sin esperar). Precisión de milisegundos:
     * PostgreSQL almacena microsegundos redondeados, y un instante con nanos podría leerse ligeramente
     * posterior al original, alterando cálculos de duración justo en el límite.
     */
    @Bean
    Clock clock() {
        return Clock.tickMillis(ZoneOffset.UTC);
    }
}
