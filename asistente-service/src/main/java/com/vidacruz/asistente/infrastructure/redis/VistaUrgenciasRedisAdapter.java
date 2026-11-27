package com.vidacruz.asistente.infrastructure.redis;

import com.vidacruz.asistente.application.port.out.VistaUrgenciasRepository;
import com.vidacruz.asistente.domain.model.EstadoUrgencias;
import com.vidacruz.asistente.domain.model.EventoTriaje;
import com.vidacruz.asistente.domain.model.NivelTriaje;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.ReactiveHashOperations;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * Vista en Redis:
 * <ul>
 *   <li>{@code urgencias:activos} — hash pacienteId → nivel de los pacientes no dados de alta. Escribir el mismo
 *       valor dos veces o borrar dos veces no cambia nada: la proyección es idempotente por construcción.</li>
 *   <li>{@code urgencias:meta} — hash con el último evento aplicado y el total de eventos procesados.</li>
 * </ul>
 */
@Repository
class VistaUrgenciasRedisAdapter implements VistaUrgenciasRepository {

    private final ReactiveHashOperations<String, String, String> hash;
    private final String claveActivos;
    private final String claveMeta;

    VistaUrgenciasRedisAdapter(ReactiveStringRedisTemplate template, @Value("${asistente.vista.prefijo:urgencias}") String prefijo) {
        this.hash = template.opsForHash();
        this.claveActivos = prefijo + ":activos";
        this.claveMeta = prefijo + ":meta";
    }

    @Override
    public Mono<Void> aplicar(EventoTriaje evento) {
        String pacienteId = evento.pacienteId().toString();
        Mono<?> cambio = evento.esAlta()
                ? hash.remove(claveActivos, pacienteId)
                : hash.put(claveActivos, pacienteId, evento.nivel().name());
        return cambio
                .then(hash.put(claveMeta, "ultimoEvento", evento.ocurridoEn().toString()))
                .then(hash.increment(claveMeta, "eventosProcesados", 1))
                .then();
    }

    @Override
    public Mono<EstadoUrgencias> estado() {
        Mono<Map<NivelTriaje, Long>> conteos = hash.values(claveActivos)
                .collect(() -> new EnumMap<NivelTriaje, Long>(NivelTriaje.class),
                        (m, nivel) -> m.merge(NivelTriaje.valueOf(nivel), 1L, Long::sum));
        Mono<Map<String, String>> meta = hash.entries(claveMeta).collectMap(Map.Entry::getKey, Map.Entry::getValue);
        return Mono.zip(conteos, meta).map(t -> {
            String ultimo = t.getT2().get("ultimoEvento");
            long procesados = Long.parseLong(t.getT2().getOrDefault("eventosProcesados", "0"));
            return EstadoUrgencias.de(t.getT1(), ultimo == null ? null : Instant.parse(ultimo), procesados);
        });
    }
}
