package com.vidacruz.triage.application.service;

import com.vidacruz.triage.application.port.in.AtenderAlertaUseCase;
import com.vidacruz.triage.application.port.out.AlertaRepository;
import com.vidacruz.triage.domain.exception.AlertaNoEncontradaException;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.util.UUID;

/** RF-06: bandeja de alertas del equipo médico y confirmación de atención (idempotente). */
@Service
public class AlertaService implements AtenderAlertaUseCase {

    private final AlertaRepository alertaRepository;
    private final Clock clock;

    public AlertaService(AlertaRepository alertaRepository, Clock clock) {
        this.alertaRepository = alertaRepository;
        this.clock = clock;
    }

    @Override
    public Flux<AlertaEscalamiento> alertasPendientes() {
        return alertaRepository.buscarPendientesDeAtencion();
    }

    @Override
    public Mono<AlertaEscalamiento> atender(UUID alertaId, String atendidaPor) {
        return alertaRepository.buscarPorId(alertaId)
                .switchIfEmpty(Mono.error(() -> new AlertaNoEncontradaException(alertaId)))
                .flatMap(a -> {
                    if (a.estaAtendida()) {
                        return Mono.just(a);
                    }
                    AlertaEscalamiento atendida = new AlertaEscalamiento(a.id(), a.pacienteId(), a.nombrePaciente(), a.nivel(),
                            a.slaMinutos(), a.minutosEsperando(), a.creadaEn(), a.estadoEntrega(), a.entregadaEn(),
                            clock.instant(), atendidaPor);
                    return alertaRepository.actualizar(atendida);
                });
    }
}
