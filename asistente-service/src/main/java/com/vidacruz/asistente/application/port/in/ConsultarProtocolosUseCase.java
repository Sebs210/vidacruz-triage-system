package com.vidacruz.asistente.application.port.in;

import com.vidacruz.asistente.domain.model.RespuestaAsistente;
import reactor.core.publisher.Mono;

/** RF-04 parte A: consulta en lenguaje natural sobre el corpus de protocolos. */
public interface ConsultarProtocolosUseCase {

    Mono<RespuestaAsistente> consultar(String pregunta);
}
