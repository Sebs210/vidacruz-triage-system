package com.vidacruz.triage.infrastructure.observabilidad;

import io.micrometer.context.ContextRegistry;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Correlación de logs: toma {@code X-Correlation-Id} (o genera uno), lo devuelve en la respuesta y lo
 * propaga por el Reactor Context al MDC de cada log (gracias a {@code Hooks.enableAutomaticContextPropagation()}
 * y al {@link ContextRegistry}). Complementa a traceId/spanId de Micrometer Tracing.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelacionWebFilter implements WebFilter {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String ATTR_CORRELATION_ID = CorrelacionWebFilter.class.getName() + ".correlationId";

    static {
        ContextRegistry.getInstance().registerThreadLocalAccessor(MDC_KEY,
                () -> MDC.get(MDC_KEY),
                valor -> MDC.put(MDC_KEY, valor),
                () -> MDC.remove(MDC_KEY));
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String recibido = exchange.getRequest().getHeaders().getFirst(HEADER);
        String correlationId = (recibido == null || recibido.isBlank() || recibido.length() > 128)
                ? UUID.randomUUID().toString()
                : recibido.trim();
        exchange.getAttributes().put(ATTR_CORRELATION_ID, correlationId);
        exchange.getResponse().getHeaders().set(HEADER, correlationId);
        return chain.filter(exchange).contextWrite(ctx -> ctx.put(MDC_KEY, correlationId));
    }
}
