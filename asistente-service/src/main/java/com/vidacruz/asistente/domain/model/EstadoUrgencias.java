package com.vidacruz.asistente.domain.model;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

/**
 * Vista materializada de la urgencia: pacientes activos (no dados de alta) por nivel, reconstruida desde Kafka.
 *
 * @param activosPorNivel   conteo por nivel (todos los niveles presentes)
 * @param totalActivos      suma de todos los niveles
 * @param ultimoEvento      instante del último evento aplicado (null si aún no se ha recibido ninguno)
 * @param eventosProcesados total de eventos aplicados a la vista
 */
public record EstadoUrgencias(Map<NivelTriaje, Long> activosPorNivel, long totalActivos, Instant ultimoEvento, long eventosProcesados) {

    public static EstadoUrgencias de(Map<NivelTriaje, Long> conteos, Instant ultimoEvento, long eventosProcesados) {
        Map<NivelTriaje, Long> completo = new EnumMap<>(NivelTriaje.class);
        long total = 0;
        for (NivelTriaje nivel : NivelTriaje.values()) {
            long n = conteos.getOrDefault(nivel, 0L);
            completo.put(nivel, n);
            total += n;
        }
        return new EstadoUrgencias(completo, total, ultimoEvento, eventosProcesados);
    }
}
