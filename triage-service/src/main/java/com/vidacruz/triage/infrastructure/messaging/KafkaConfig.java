package com.vidacruz.triage.infrastructure.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.kafka.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import reactor.kafka.sender.KafkaSender;
import reactor.kafka.sender.SenderOptions;

import java.util.Map;

@Configuration
class KafkaConfig {

    /** Productor reactivo idempotente con acks=all: sin duplicados por reintentos y sin pérdida por caída de líder. */
    @Bean
    KafkaSender<String, String> kafkaSender(KafkaProperties kafkaProperties) {
        Map<String, Object> props = kafkaProperties.buildProducerProperties();
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.putIfAbsent(ProducerConfig.ACKS_CONFIG, "all");
        props.putIfAbsent(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.putIfAbsent(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000);
        props.putIfAbsent(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5_000);
        SenderOptions<String, String> options = SenderOptions.<String, String>create(props)
                .maxInFlight(256)
                .stopOnError(false);
        return KafkaSender.create(options);
    }

    /** Crea el topic si no existe (KafkaAdmin autoconfigurado). La replicación la decide el clúster. */
    @Bean
    NewTopic topicEventosTriaje(OutboxProperties properties) {
        return TopicBuilder.name(properties.topicEventos()).partitions(3).build();
    }
}
