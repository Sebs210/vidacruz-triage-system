package com.vidacruz.triage.infrastructure.observabilidad;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeClusterOptions;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.ReactiveHealthIndicator;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

import java.time.Duration;

/** Health de Kafka no bloqueante (describeCluster con timeout). Forma parte del grupo readiness. */
@Component("kafka")
class KafkaHealthIndicator implements ReactiveHealthIndicator, AutoCloseable {

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final AdminClient admin;

    KafkaHealthIndicator(KafkaAdmin kafkaAdmin) {
        this.admin = AdminClient.create(kafkaAdmin.getConfigurationProperties());
    }

    @Override
    public Mono<Health> health() {
        return Mono.defer(() -> Mono.fromCompletionStage(
                        admin.describeCluster(new DescribeClusterOptions().timeoutMs((int) TIMEOUT.toMillis()))
                                .nodes().toCompletionStage()))
                .timeout(TIMEOUT)
                .map(nodos -> Health.up().withDetail("nodos", nodos.size()).build())
                .onErrorResume(e -> Mono.just(Health.down().withDetail("error", e.getClass().getSimpleName() + ": " + e.getMessage()).build()));
    }

    @Override
    public void close() {
        admin.close(Duration.ofSeconds(2));
    }
}
