package com.vidacruz.asistente.infrastructure.ia;

import com.vidacruz.asistente.application.port.out.GeneradorRespuestas;
import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/** Cableado de los adaptadores de IA. Un único circuit breaker "llm" protege chat y embeddings (mismo proveedor). */
@Configuration
class IaConfig {

    static final String CIRCUITO_LLM = "llm";

    @ConfigurationProperties(prefix = "asistente.llm")
    record LlmProperties(@DefaultValue("20s") Duration timeoutChat, @DefaultValue("10s") Duration timeoutEmbeddings) {
    }

    @Bean
    GeneradorRespuestas generadorRespuestas(ChatModel chatModel, CircuitBreakerRegistry registry, LlmProperties props, MeterRegistry meters) {
        return new SpringAiGenerador(chatModel, registry.circuitBreaker(CIRCUITO_LLM), props.timeoutChat(), meters);
    }

    @Bean
    ProveedorEmbeddings proveedorEmbeddings(EmbeddingModel embeddingModel, CircuitBreakerRegistry registry, LlmProperties props) {
        return new SpringAiEmbeddings(embeddingModel, registry.circuitBreaker(CIRCUITO_LLM), props.timeoutEmbeddings());
    }
}
