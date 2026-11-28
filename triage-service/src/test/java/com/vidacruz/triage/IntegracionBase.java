package com.vidacruz.triage;

import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de los tests de integración: PostgreSQL y Kafka reales en Testcontainers, compartidos por toda la JVM.
 * El reloj se fija con {@code RelojDePrueba} para probar el SLA sin esperar.
 * <p>
 * Cada clase cierra su contexto al terminar ({@code @DirtiesContext}): un contexto en caché mantendría vivos su
 * monitor de SLA y su relé del outbox, que seguirían actuando sobre la base compartida con un reloj ajeno
 * (p. ej. el reporte fija el reloj en 2030 y escalaría los pacientes de los demás tests).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "triage.seguridad.api-keys=tests:clave-de-prueba,otro:otra-clave",
        "triage.escalamiento.intervalo=200ms",
        "triage.outbox.intervalo=200ms",
        "triage.sla.niveles.CRITICO=5m",
        "triage.sla.niveles.URGENTE=10m",
        "triage.sla.niveles.URGENTE_2=30m",
        "triage.sla.niveles.NO_URGENTE=60m",
        "triage.sla.niveles.NO_URGENTE_2=120m",
        "management.otlp.tracing.export.enabled=false",
        "logging.level.org.testcontainers=WARN"
})
@AutoConfigureObservability
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public abstract class IntegracionBase {

    public static final String API_KEY = "clave-de-prueba";

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("triage").withUsername("triage").withPassword("triage");

    static final KafkaContainer KAFKA = new KafkaContainer(DockerImageName.parse("apache/kafka-native:3.9.1"));

    static {
        POSTGRES.start();
        KAFKA.start();
    }

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registry) {
        registry.add("spring.r2dbc.url", () -> "r2dbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getFirstMappedPort() + "/triage");
        registry.add("spring.r2dbc.username", POSTGRES::getUsername);
        registry.add("spring.r2dbc.password", POSTGRES::getPassword);
        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }
}
