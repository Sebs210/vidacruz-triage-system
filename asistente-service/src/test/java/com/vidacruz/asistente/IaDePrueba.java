package com.vidacruz.asistente;

import com.vidacruz.asistente.application.port.out.GeneradorRespuestas;
import com.vidacruz.asistente.application.port.out.ProveedorEmbeddings;
import com.vidacruz.asistente.domain.exception.LlmNoDisponibleException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import reactor.core.publisher.Mono;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Dobles del proveedor de IA para los tests de integración:
 * <ul>
 *   <li>{@link EmbeddingsDePrueba}: bolsa de palabras (sin tildes, sin stopwords, raíces de 6 letras) proyectada
 *       en 1536 dimensiones. La similitud coseno refleja solapamiento léxico: suficiente para que las preguntas del
 *       enunciado recuperen su protocolo y la de diabetes no recupere ninguno.</li>
 *   <li>{@link GeneradorConGuion}: devuelve lo que el test programe (JSON, basura o error) y registra los prompts.
 *       Pasa por el mismo circuit breaker "llm" que el adaptador real.</li>
 * </ul>
 */
@TestConfiguration
public class IaDePrueba {

    public static final int DIMENSIONES = 1536;

    public static class EmbeddingsDePrueba implements ProveedorEmbeddings {
        static final Set<String> STOPWORDS = Set.of("el", "la", "los", "las", "de", "del", "en", "y", "o", "a", "un", "una", "que", "se",
                "es", "son", "para", "por", "con", "sin", "al", "lo", "su", "sus", "mas", "ante", "tras", "si", "hay", "cual", "cuales",
                "cuando", "como", "ml", "kg", "mmhg", "min");

        public static float[] vector(String texto) {
            float[] v = new float[DIMENSIONES];
            String limpio = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
            for (String token : limpio.split("[^a-z0-9]+")) {
                if (token.length() < 3 || STOPWORDS.contains(token)) {
                    continue;
                }
                String raiz = token.length() > 6 ? token.substring(0, 6) : token;
                v[Math.floorMod(raiz.hashCode(), DIMENSIONES)] += 1f;
            }
            double norma = 0;
            for (float x : v) {
                norma += x * x;
            }
            norma = Math.sqrt(norma);
            if (norma > 0) {
                for (int i = 0; i < v.length; i++) {
                    v[i] /= (float) norma;
                }
            }
            return v;
        }

        @Override
        public Mono<float[]> embed(String texto) {
            return Mono.fromSupplier(() -> vector(texto));
        }

        @Override
        public Mono<List<float[]>> embedTodos(List<String> textos) {
            return Mono.fromSupplier(() -> textos.stream().map(EmbeddingsDePrueba::vector).toList());
        }
    }

    public static class GeneradorConGuion implements GeneradorRespuestas {
        private final AtomicReference<Function<String, Mono<String>>> guion = new AtomicReference<>(m -> Mono.just("{}"));
        private final List<String> prompts = new CopyOnWriteArrayList<>();
        private final CircuitBreakerRegistry registry;

        GeneradorConGuion(CircuitBreakerRegistry registry) {
            this.registry = registry;
        }

        /** Programa la respuesta en función del mensaje de usuario (contexto + pregunta). */
        public void responder(Function<String, Mono<String>> f) {
            guion.set(f);
        }

        public void responderJson(String json) {
            guion.set(m -> Mono.just(json));
        }

        public void fallar(String motivo) {
            guion.set(m -> Mono.error(new RuntimeException(motivo)));
        }

        public List<String> prompts() {
            return prompts;
        }

        public void reiniciarCircuito() {
            registry.circuitBreaker("llm").reset();
        }

        @Override
        public Mono<String> generar(String instruccionesSistema, String mensajeUsuario) {
            prompts.add(mensajeUsuario);
            return Mono.defer(() -> guion.get().apply(mensajeUsuario))
                    .transformDeferred(CircuitBreakerOperator.of(registry.circuitBreaker("llm")))
                    .onErrorMap(e -> e instanceof LlmNoDisponibleException ? e
                            : new LlmNoDisponibleException("fallo simulado: " + e.getMessage(), e,
                            e instanceof io.github.resilience4j.circuitbreaker.CallNotPermittedException));
        }
    }

    @Bean
    @Primary
    public EmbeddingsDePrueba embeddingsDePrueba() {
        return new EmbeddingsDePrueba();
    }

    @Bean
    @Primary
    public GeneradorConGuion generadorConGuion(CircuitBreakerRegistry registry) {
        return new GeneradorConGuion(registry);
    }
}
