package com.vidacruz.asistente.application.port.out;

import com.vidacruz.asistente.domain.model.EstadoUrgencias;
import com.vidacruz.asistente.domain.model.EventoTriaje;
import reactor.core.publisher.Mono;

/** Persistencia de la vista de urgencias (Redis). Aplicar el mismo evento dos veces no altera el resultado. */
public interface VistaUrgenciasRepository {

    Mono<Void> aplicar(EventoTriaje evento);

    Mono<EstadoUrgencias> estado();
}
