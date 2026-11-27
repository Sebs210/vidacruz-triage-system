package com.vidacruz.triage.application.port.in;

import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.Map;

/** RF-05: reporte de operación agrupado por hora. */
public interface ReporteOperacionUseCase {

    Flux<FilaReporteOperacion> generar(Instant desde, Instant hasta);

    /**
     * @param hora                 inicio de la hora (UTC)
     * @param totalRegistrados     pacientes registrados en esa hora
     * @param conteoPorNivel       conteo por nivel de triaje (todos los niveles presentes, 0 si no hubo)
     * @param pacientesAtendidos   pacientes de esa hora que ya entraron a consulta
     * @param esperaPromedioMin    promedio registro → primera consulta (minutos), null si nadie entró a consulta
     * @param esperaP95Min         percentil 95 de esa espera (minutos), null si nadie entró a consulta
     * @param esperaMaximaMin      espera máxima (minutos), null si nadie entró a consulta
     * @param escalados            pacientes de esa hora que fueron escalados
     * @param rankingVolumen       posición de la hora por volumen de registros dentro del rango (1 = hora pico)
     */
    record FilaReporteOperacion(
            Instant hora,
            long totalRegistrados,
            Map<String, Long> conteoPorNivel,
            long pacientesAtendidos,
            Double esperaPromedioMin,
            Double esperaP95Min,
            Double esperaMaximaMin,
            long escalados,
            long rankingVolumen) {
    }
}
