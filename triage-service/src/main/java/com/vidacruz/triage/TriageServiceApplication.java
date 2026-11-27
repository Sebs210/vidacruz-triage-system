package com.vidacruz.triage;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;
import reactor.core.publisher.Hooks;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class TriageServiceApplication {

    public static void main(String[] args) {
        // Propaga el contexto de trazas/MDC (correlationId, traceId) a través de los operadores de Reactor.
        Hooks.enableAutomaticContextPropagation();
        SpringApplication.run(TriageServiceApplication.class, args);
    }
}
