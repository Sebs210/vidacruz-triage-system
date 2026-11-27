package com.vidacruz.triage.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
class ConfiguracionBase {

    /** Reloj inyectable: los tests fijan el tiempo para probar SLA sin esperar. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
