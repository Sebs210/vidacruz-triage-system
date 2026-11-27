package com.vidacruz.asistente.application.port.in;

import com.vidacruz.asistente.domain.model.EstadoUrgencias;
import reactor.core.publisher.Mono;

/** RF-04 parte B: estado de la urgencia en tiempo real. */
public interface ConsultarEstadoUrgenciasUseCase {

    Mono<EstadoUrgencias> estado();
}
