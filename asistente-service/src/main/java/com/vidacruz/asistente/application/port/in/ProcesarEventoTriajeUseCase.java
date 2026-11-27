package com.vidacruz.asistente.application.port.in;

import com.vidacruz.asistente.domain.model.EventoTriaje;
import reactor.core.publisher.Mono;

/** Aplica un evento de {@code triaje.eventos} a la vista de urgencias. */
public interface ProcesarEventoTriajeUseCase {

    Mono<Void> procesar(EventoTriaje evento);
}
