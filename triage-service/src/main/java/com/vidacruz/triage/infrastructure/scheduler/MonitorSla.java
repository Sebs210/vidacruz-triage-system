package com.vidacruz.triage.infrastructure.scheduler;

import com.vidacruz.triage.application.port.in.EscalarPacientesUseCase;
import com.vidacruz.triage.application.service.EscalamientoProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * RF-03: proceso de fondo reactivo. Usa {@code Flux.interval + concatMap} en lugar de {@code @Scheduled}
 * para garantizar que nunca se solapan dos pasadas y que no se bloquea ningún hilo mientras se evalúa.
 */
@Component
class MonitorSla implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MonitorSla.class);

    private final EscalarPacientesUseCase escalarPacientes;
    private final EscalamientoProperties properties;
    private volatile Disposable suscripcion;

    MonitorSla(EscalarPacientesUseCase escalarPacientes, EscalamientoProperties properties) {
        this.escalarPacientes = escalarPacientes;
        this.properties = properties;
    }

    @Override
    public void start() {
        if (!properties.habilitado()) {
            log.warn("Monitor de SLA deshabilitado por configuración");
            return;
        }
        suscripcion = Flux.interval(properties.intervalo(), properties.intervalo())
                .onBackpressureDrop()
                .concatMap(tick -> escalarPacientes.escalarPacientesVencidos()
                        .count()
                        .doOnNext(n -> {
                            if (n > 0) {
                                log.info("Pasada de SLA: {} paciente(s) escalado(s)", n);
                            }
                        })
                        .onErrorResume(e -> {
                            log.error("Error en la pasada del monitor de SLA: {}", e.toString());
                            return Mono.empty();
                        }), 1)
                .subscribe();
        log.info("Monitor de SLA iniciado (intervalo={})", properties.intervalo());
    }

    @Override
    public void stop() {
        if (suscripcion != null) {
            suscripcion.dispose();
        }
    }

    @Override
    public boolean isRunning() {
        return suscripcion != null && !suscripcion.isDisposed();
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }
}
