package com.vidacruz.triage.infrastructure.web;

import com.vidacruz.triage.application.port.in.ReporteOperacionUseCase;
import com.vidacruz.triage.application.port.in.ReporteOperacionUseCase.FilaReporteOperacion;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;

/** RF-05: GET /triage/reportes/operacion?desde=...&hasta=... (ISO 8601). */
@RestController
@RequestMapping("/triage/reportes")
class ReporteController {

    private final ReporteOperacionUseCase reporte;

    ReporteController(ReporteOperacionUseCase reporte) {
        this.reporte = reporte;
    }

    @GetMapping("/operacion")
    Mono<ReporteOperacionResponse> operacion(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant hasta) {
        return reporte.generar(desde, hasta)
                .collectList()
                .map(filas -> new ReporteOperacionResponse(desde, hasta, "hora", filas));
    }

    record ReporteOperacionResponse(Instant desde, Instant hasta, String agrupadoPor, List<FilaReporteOperacion> filas) {
    }
}
