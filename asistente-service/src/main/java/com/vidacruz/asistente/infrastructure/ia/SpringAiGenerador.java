package com.vidacruz.asistente.infrastructure.ia;

import com.vidacruz.asistente.application.port.out.GeneradorRespuestas;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;

/**
 * Adaptador Spring AI para el modelo de chat. Usa la API de streaming (reactiva de extremo a extremo con el
 * SDK async de Azure) y concatena los fragmentos. Protegido por circuit breaker + timeout (Resilience4j) y
 * medido con {@code asistente.llm.latencia}.
 */
class SpringAiGenerador implements GeneradorRespuestas {

    private static final Logger log = LoggerFactory.getLogger(SpringAiGenerador.class);

    private final ChatModel modelo;
    private final CircuitBreaker circuitBreaker;
    private final Duration timeout;
    private final Timer latencia;
    private final MeterRegistry registry;

    SpringAiGenerador(ChatModel modelo, CircuitBreaker circuitBreaker, Duration timeout, MeterRegistry registry) {
        this.modelo = modelo;
        this.circuitBreaker = circuitBreaker;
        this.timeout = timeout;
        this.registry = registry;
        this.latencia = Timer.builder("asistente.llm.latencia")
                .description("Latencia de las llamadas al proveedor de LLM")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry);
    }

    @Override
    public Mono<String> generar(String instruccionesSistema, String mensajeUsuario) {
        Prompt prompt = new Prompt(List.of(new SystemMessage(instruccionesSistema), new UserMessage(mensajeUsuario)));
        return Mono.defer(() -> {
                    long inicio = System.nanoTime();
                    return modelo.stream(prompt)
                            .map(SpringAiGenerador::texto)
                            .collect(StringBuilder::new, StringBuilder::append)
                            .map(StringBuilder::toString)
                            .doOnSuccess(r -> latencia.record(Duration.ofNanos(System.nanoTime() - inicio)))
                            .doOnError(e -> registry.counter("asistente.llm.errores", "tipo", e.getClass().getSimpleName()).increment());
                })
                .timeout(timeout)
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .doOnError(e -> log.warn("Fallo del proveedor de LLM: {}", e.toString()))
                .onErrorMap(ErroresLlm::traducir);
    }

    private static String texto(ChatResponse respuesta) {
        if (respuesta == null || respuesta.getResult() == null || respuesta.getResult().getOutput() == null) {
            return "";
        }
        String t = respuesta.getResult().getOutput().getText();
        return t == null ? "" : t;
    }
}
