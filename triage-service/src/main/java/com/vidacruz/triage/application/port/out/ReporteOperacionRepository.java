package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.application.port.in.ReporteOperacionUseCase.FilaReporteOperacion;
import reactor.core.publisher.Flux;

import java.time.Instant;

/**
 * Reporte de operación (RF-05). Los agregados se calculan en la base de datos con SQL avanzado,
 * nunca iterando en memoria.
 */
public interface ReporteOperacionRepository {

    Flux<FilaReporteOperacion> reportePorHora(Instant desde, Instant hasta);
}
