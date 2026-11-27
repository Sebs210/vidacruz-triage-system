package com.vidacruz.triage.infrastructure.web;

import com.vidacruz.triage.application.port.in.AtenderAlertaUseCase;
import com.vidacruz.triage.infrastructure.web.dto.AlertaResponse;
import com.vidacruz.triage.infrastructure.web.dto.AtenderAlertaRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** RF-06: bandeja de alertas de escalamiento del equipo médico (ver ADR-005). */
@RestController
@RequestMapping("/triage/alertas")
class AlertaController {

    private final AtenderAlertaUseCase atenderAlerta;

    AlertaController(AtenderAlertaUseCase atenderAlerta) {
        this.atenderAlerta = atenderAlerta;
    }

    /** Alertas aún no atendidas, de la más antigua a la más reciente. */
    @GetMapping("/pendientes")
    Flux<AlertaResponse> pendientes() {
        return atenderAlerta.alertasPendientes().map(AlertaResponse::desde);
    }

    /** Confirmación de atención (idempotente). */
    @PostMapping("/{id}/atender")
    Mono<AlertaResponse> atender(@PathVariable UUID id, @Valid @RequestBody AtenderAlertaRequest request) {
        return atenderAlerta.atender(id, request.atendidaPor().trim()).map(AlertaResponse::desde);
    }
}
