package com.vidacruz.asistente.infrastructure.observabilidad;

import com.vidacruz.asistente.application.port.out.MetricasAsistente;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;

/**
 * {@code asistente_consultas_total{resultado}}, {@code asistente_rag_fragmentos} (distribución),
 * {@code asistente_vista_eventos_total{tipo}}. La latencia del LLM la registra el adaptador ({@code asistente_llm_latencia}).
 */
@Component
class MicrometerMetricasAsistente implements MetricasAsistente {

    private final Map<Resultado, Counter> consultas = new EnumMap<>(Resultado.class);
    private final DistributionSummary fragmentos;
    private final MeterRegistry registry;

    MicrometerMetricasAsistente(MeterRegistry registry) {
        this.registry = registry;
        for (Resultado r : Resultado.values()) {
            consultas.put(r, Counter.builder("asistente.consultas").description("Consultas al asistente por resultado")
                    .tag("resultado", r.name().toLowerCase()).register(registry));
        }
        fragmentos = DistributionSummary.builder("asistente.rag.fragmentos")
                .description("Fragmentos del corpus recuperados por consulta").register(registry);
    }

    @Override
    public void consulta(Resultado resultado) {
        consultas.get(resultado).increment();
    }

    @Override
    public void fragmentosRecuperados(int cantidad) {
        fragmentos.record(cantidad);
    }

    @Override
    public void eventoVista(String tipo) {
        registry.counter("asistente.vista.eventos", "tipo", tipo).increment();
    }
}
