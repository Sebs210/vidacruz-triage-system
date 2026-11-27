package com.vidacruz.asistente.infrastructure.web;

import com.vidacruz.asistente.application.port.in.ConsultarEstadoUrgenciasUseCase;
import com.vidacruz.asistente.application.port.in.ConsultarProtocolosUseCase;
import com.vidacruz.asistente.domain.model.EstadoUrgencias;
import com.vidacruz.asistente.domain.model.Fuente;
import com.vidacruz.asistente.domain.model.RespuestaAsistente;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/asistente")
class AsistenteController {

    private final ConsultarProtocolosUseCase consultarProtocolos;
    private final ConsultarEstadoUrgenciasUseCase estadoUrgencias;

    AsistenteController(ConsultarProtocolosUseCase consultarProtocolos, ConsultarEstadoUrgenciasUseCase estadoUrgencias) {
        this.consultarProtocolos = consultarProtocolos;
        this.estadoUrgencias = estadoUrgencias;
    }

    record ConsultaRequest(
            @NotBlank(message = "la pregunta es obligatoria")
            @Size(min = 5, max = 500, message = "la pregunta debe tener entre 5 y 500 caracteres")
            String pregunta) {
    }

    record FuenteResponse(String protocolo, String seccion) {
        static FuenteResponse desde(Fuente f) {
            return new FuenteResponse(f.protocolo(), f.seccion());
        }
    }

    /** RF-04 A: {@code {"respuesta": "...", "fuentes": [{"protocolo": "PROTO-XXX", "seccion": "..."}], "tipo": "..."}} */
    record ConsultaResponse(String respuesta, List<FuenteResponse> fuentes, String tipo) {
        static ConsultaResponse desde(RespuestaAsistente r) {
            return new ConsultaResponse(r.respuesta(), r.fuentes().stream().map(FuenteResponse::desde).toList(), r.tipo().name());
        }
    }

    /** RF-04 B */
    record EstadoUrgenciasResponse(Map<String, Long> activosPorNivel, long totalActivos, Instant ultimoEvento, long eventosProcesados) {
        static EstadoUrgenciasResponse desde(EstadoUrgencias e) {
            Map<String, Long> porNivel = new java.util.LinkedHashMap<>();
            e.activosPorNivel().forEach((k, v) -> porNivel.put(k.name(), v));
            return new EstadoUrgenciasResponse(porNivel, e.totalActivos(), e.ultimoEvento(), e.eventosProcesados());
        }
    }

    @PostMapping("/consulta")
    Mono<ConsultaResponse> consulta(@Valid @RequestBody ConsultaRequest request) {
        return consultarProtocolos.consultar(request.pregunta()).map(ConsultaResponse::desde);
    }

    @GetMapping("/estado-urgencias")
    Mono<EstadoUrgenciasResponse> estadoUrgencias() {
        return estadoUrgencias.estado().map(EstadoUrgenciasResponse::desde);
    }
}
