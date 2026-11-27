package com.vidacruz.asistente.application.service;

import com.vidacruz.asistente.application.port.in.ConsultarEstadoUrgenciasUseCase;
import com.vidacruz.asistente.application.port.in.ProcesarEventoTriajeUseCase;
import com.vidacruz.asistente.application.port.out.MetricasAsistente;
import com.vidacruz.asistente.application.port.out.VistaUrgenciasRepository;
import com.vidacruz.asistente.domain.model.EstadoUrgencias;
import com.vidacruz.asistente.domain.model.EventoTriaje;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/** RF-04 parte B: proyección de eventos → vista de urgencias. */
@Service
public class VistaUrgenciasService implements ProcesarEventoTriajeUseCase, ConsultarEstadoUrgenciasUseCase {

    private final VistaUrgenciasRepository repositorio;
    private final MetricasAsistente metricas;

    public VistaUrgenciasService(VistaUrgenciasRepository repositorio, MetricasAsistente metricas) {
        this.repositorio = repositorio;
        this.metricas = metricas;
    }

    @Override
    public Mono<Void> procesar(EventoTriaje evento) {
        return repositorio.aplicar(evento).doOnSuccess(v -> metricas.eventoVista(evento.tipo()));
    }

    @Override
    public Mono<EstadoUrgencias> estado() {
        return repositorio.estado();
    }
}
