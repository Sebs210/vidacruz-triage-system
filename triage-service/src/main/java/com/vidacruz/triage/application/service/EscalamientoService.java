package com.vidacruz.triage.application.service;

import com.vidacruz.triage.application.port.in.EscalarPacientesUseCase;
import com.vidacruz.triage.application.port.out.AlertaRepository;
import com.vidacruz.triage.application.port.out.AuditoriaRepository;
import com.vidacruz.triage.application.port.out.MetricasTriaje;
import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import com.vidacruz.triage.application.port.out.PacienteRepository;
import com.vidacruz.triage.application.port.out.PublicadorEventos;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import com.vidacruz.triage.domain.model.EventoTriaje;
import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import com.vidacruz.triage.domain.model.TipoEvento;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * RF-03 + RF-06. Por cada paciente con SLA vencido:
 * <ol>
 *   <li>Transacción: marcar escalado (UPDATE condicional → idempotente, RN-03), auditoría, evento outbox y alerta persistida.</li>
 *   <li>Fuera de la transacción: entrega best-effort de la alerta por el canal configurado y registro del resultado.</li>
 * </ol>
 * Un fallo en un paciente no interrumpe la evaluación de los demás.
 */
@Service
public class EscalamientoService implements EscalarPacientesUseCase {

    private static final Logger log = LoggerFactory.getLogger(EscalamientoService.class);

    private final PacienteRepository pacienteRepository;
    private final AuditoriaRepository auditoriaRepository;
    private final PublicadorEventos publicadorEventos;
    private final AlertaRepository alertaRepository;
    private final NotificadorAlertas notificadorAlertas;
    private final MetricasTriaje metricas;
    private final TransactionalOperator tx;
    private final Clock clock;
    private final int tamanoLote;

    public EscalamientoService(PacienteRepository pacienteRepository,
                               AuditoriaRepository auditoriaRepository,
                               PublicadorEventos publicadorEventos,
                               AlertaRepository alertaRepository,
                               NotificadorAlertas notificadorAlertas,
                               MetricasTriaje metricas,
                               TransactionalOperator tx,
                               Clock clock,
                               EscalamientoProperties properties) {
        this.pacienteRepository = pacienteRepository;
        this.auditoriaRepository = auditoriaRepository;
        this.publicadorEventos = publicadorEventos;
        this.alertaRepository = alertaRepository;
        this.notificadorAlertas = notificadorAlertas;
        this.metricas = metricas;
        this.tx = tx;
        this.clock = clock;
        this.tamanoLote = properties.tamanoLote();
    }

    @Override
    public Flux<Paciente> escalarPacientesVencidos() {
        Instant ahora = clock.instant();
        return pacienteRepository.buscarConSlaVencido(ahora, tamanoLote)
                .concatMap(candidato -> escalar(candidato.id(), ahora)
                        .onErrorResume(e -> {
                            log.error("Error escalando paciente {}: {}", candidato.id(), e.toString());
                            return Mono.empty();
                        }));
    }

    /** Escala un paciente concreto. Devuelve vacío si ya estaba escalado o ya no es escalable (RN-03). */
    public Mono<Paciente> escalar(UUID pacienteId, Instant ahora) {
        Mono<Resultado> transaccion = pacienteRepository.marcarEscalado(pacienteId, ahora)
                .flatMap(escalado -> {
                    AlertaEscalamiento alerta = AlertaEscalamiento.nueva(escalado, ahora);
                    return auditoriaRepository.registrar(RegistroAuditoria.de(
                                    escalado.id(), ahora, escalado.estado(), escalado.estado(), TipoEvento.PACIENTE_ESCALADO,
                                    "SLA de " + escalado.slaMinutos() + " min superado; esperando " + alerta.minutosEsperando() + " min"))
                            .then(publicadorEventos.publicar(EventoTriaje.escalado(escalado)))
                            .then(alertaRepository.guardar(alerta))
                            .map(a -> new Resultado(escalado, a));
                });

        return tx.transactional(transaccion)
                .doOnNext(r -> {
                    metricas.escalamiento(r.paciente().nivel());
                    log.warn("Paciente {} escalado: nivel={} sla={}min esperando={}min",
                            r.paciente().id(), r.paciente().nivel(), r.paciente().slaMinutos(), r.alerta().minutosEsperando());
                })
                .flatMap(r -> entregarAlerta(r.alerta()).thenReturn(r.paciente()));
    }

    private Mono<Void> entregarAlerta(AlertaEscalamiento alerta) {
        return notificadorAlertas.notificar(alerta)
                .onErrorResume(e -> {
                    log.error("Fallo entregando alerta {}: {}", alerta.id(), e.toString());
                    return Mono.just(false);
                })
                .flatMap(entregada -> {
                    metricas.alertaEntregada(entregada);
                    Instant ahora = clock.instant();
                    AlertaEscalamiento actualizada = new AlertaEscalamiento(alerta.id(), alerta.pacienteId(), alerta.nombrePaciente(),
                            alerta.nivel(), alerta.slaMinutos(), alerta.minutosEsperando(), alerta.creadaEn(),
                            entregada ? AlertaEscalamiento.EstadoEntrega.ENTREGADA : AlertaEscalamiento.EstadoEntrega.FALLIDA,
                            entregada ? ahora : null, alerta.atendidaEn(), alerta.atendidaPor());
                    return alertaRepository.actualizar(actualizada);
                })
                .then();
    }

    private record Resultado(Paciente paciente, AlertaEscalamiento alerta) {
    }
}
