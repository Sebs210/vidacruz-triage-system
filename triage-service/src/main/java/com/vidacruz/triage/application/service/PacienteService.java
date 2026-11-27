package com.vidacruz.triage.application.service;

import com.vidacruz.triage.application.port.in.CambiarEstadoUseCase;
import com.vidacruz.triage.application.port.in.ConsultarPacienteUseCase;
import com.vidacruz.triage.application.port.in.RegistrarPacienteUseCase;
import com.vidacruz.triage.application.port.out.AuditoriaRepository;
import com.vidacruz.triage.application.port.out.MetricasTriaje;
import com.vidacruz.triage.application.port.out.PacienteRepository;
import com.vidacruz.triage.application.port.out.PoliticaSla;
import com.vidacruz.triage.application.port.out.PublicadorEventos;
import com.vidacruz.triage.domain.exception.PacienteNoEncontradoException;
import com.vidacruz.triage.domain.model.EstadoPaciente;
import com.vidacruz.triage.domain.model.EventoTriaje;
import com.vidacruz.triage.domain.model.NivelTriaje;
import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import com.vidacruz.triage.domain.model.TipoEvento;
import com.vidacruz.triage.domain.service.ClasificadorTriaje;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Casos de uso RF-01 y RF-02. Cada operación de escritura persiste el paciente, la auditoría (RN-04)
 * y el evento (outbox) en una única transacción reactiva.
 */
@Service
public class PacienteService implements RegistrarPacienteUseCase, CambiarEstadoUseCase, ConsultarPacienteUseCase {

    private static final Logger log = LoggerFactory.getLogger(PacienteService.class);

    private final PacienteRepository pacienteRepository;
    private final AuditoriaRepository auditoriaRepository;
    private final PublicadorEventos publicadorEventos;
    private final PoliticaSla politicaSla;
    private final MetricasTriaje metricas;
    private final Clock clock;

    public PacienteService(PacienteRepository pacienteRepository,
                           AuditoriaRepository auditoriaRepository,
                           PublicadorEventos publicadorEventos,
                           PoliticaSla politicaSla,
                           MetricasTriaje metricas,
                           Clock clock) {
        this.pacienteRepository = pacienteRepository;
        this.auditoriaRepository = auditoriaRepository;
        this.publicadorEventos = publicadorEventos;
        this.politicaSla = politicaSla;
        this.metricas = metricas;
        this.clock = clock;
    }

    @Override
    @Transactional
    public Mono<Paciente> registrar(ComandoRegistrarPaciente comando) {
        return Mono.fromSupplier(() -> {
                    Instant ahora = clock.instant();
                    NivelTriaje nivel = ClasificadorTriaje.clasificar(comando.signosVitales(), comando.quejaPrincipal());
                    return Paciente.registrar(UUID.randomUUID(), comando.nombreCompleto().trim(), comando.edad(),
                            comando.signosVitales(), comando.quejaPrincipal().trim(), nivel, politicaSla.slaMinutos(nivel), ahora);
                })
                .flatMap(pacienteRepository::guardar)
                .flatMap(guardado -> auditoriaRepository.registrar(RegistroAuditoria.de(
                                guardado.id(), guardado.fechaRegistro(), null, EstadoPaciente.REGISTRADO,
                                TipoEvento.PACIENTE_REGISTRADO, "Clasificado como " + guardado.nivel() + " (SLA " + guardado.slaMinutos() + " min)"))
                        .then(publicadorEventos.publicar(EventoTriaje.registrado(guardado)))
                        .thenReturn(guardado))
                .doOnSuccess(p -> {
                    metricas.clasificacion(p.nivel());
                    log.info("Paciente registrado id={} nivel={} slaMinutos={}", p.id(), p.nivel(), p.slaMinutos());
                });
    }

    @Override
    @Transactional
    public Mono<Paciente> cambiarEstado(UUID pacienteId, EstadoPaciente nuevoEstado) {
        return pacienteRepository.buscarPorId(pacienteId)
                .switchIfEmpty(Mono.error(() -> new PacienteNoEncontradoException(pacienteId)))
                .flatMap(actual -> {
                    Instant ahora = clock.instant();
                    // transicionarA lanza TransicionInvalidaException → se convierte en señal de error del Mono
                    Paciente nuevo = actual.transicionarA(nuevoEstado, ahora);
                    return pacienteRepository.actualizar(nuevo)
                            .flatMap(persistido -> auditoriaRepository.registrar(RegistroAuditoria.de(
                                            persistido.id(), ahora, actual.estado(), persistido.estado(),
                                            TipoEvento.paraTransicion(persistido.estado()), null))
                                    .then(publicadorEventos.publicar(EventoTriaje.transicion(actual, persistido)))
                                    .thenReturn(persistido));
                })
                .doOnSuccess(p -> log.info("Paciente {} pasó a {}", p.id(), p.estado()));
    }

    @Override
    public Mono<DetallePaciente> consultar(UUID pacienteId) {
        return pacienteRepository.buscarPorId(pacienteId)
                .switchIfEmpty(Mono.error(() -> new PacienteNoEncontradoException(pacienteId)))
                .flatMap(p -> auditoriaRepository.buscarPorPaciente(pacienteId).collectList()
                        .map(auditoria -> new DetallePaciente(p, p.tiempoEnEstadoActual(clock.instant()), auditoria)));
    }
}
