package com.vidacruz.triage.application.service;

import com.vidacruz.triage.application.port.out.AlertaRepository;
import com.vidacruz.triage.application.port.out.AuditoriaRepository;
import com.vidacruz.triage.application.port.out.MetricasTriaje;
import com.vidacruz.triage.application.port.out.NotificadorAlertas;
import com.vidacruz.triage.application.port.out.PacienteRepository;
import com.vidacruz.triage.application.port.out.PublicadorEventos;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import com.vidacruz.triage.domain.model.NivelTriaje;
import com.vidacruz.triage.domain.model.Paciente;
import com.vidacruz.triage.domain.model.SignosVitales;
import com.vidacruz.triage.domain.model.TipoEvento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.ReactiveTransaction;
import org.springframework.transaction.ReactiveTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.reactive.TransactionalOperator;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("EscalamientoService (unitario, sin base de datos)")
class EscalamientoServiceTest {

    private static final Instant T0 = Instant.parse("2026-11-27T10:00:00Z");

    PacienteRepository pacientes = mock(PacienteRepository.class);
    AuditoriaRepository auditoria = mock(AuditoriaRepository.class);
    PublicadorEventos publicador = mock(PublicadorEventos.class);
    AlertaRepository alertas = mock(AlertaRepository.class);
    NotificadorAlertas notificador = mock(NotificadorAlertas.class);
    MetricasTriaje metricas = mock(MetricasTriaje.class);
    Clock clock = Clock.fixed(T0.plus(Duration.ofMinutes(7)), ZoneOffset.UTC);

    EscalamientoService service;
    Paciente critico;

    @BeforeEach
    void setUp() {
        // TransactionalOperator sin transacción real: pasa el Mono tal cual
        ReactiveTransactionManager tm = mock(ReactiveTransactionManager.class);
        ReactiveTransaction tx = mock(ReactiveTransaction.class);
        when(tm.getReactiveTransaction(any(TransactionDefinition.class))).thenReturn(Mono.just(tx));
        when(tm.commit(tx)).thenReturn(Mono.empty());
        when(tm.rollback(tx)).thenReturn(Mono.empty());
        service = new EscalamientoService(pacientes, auditoria, publicador, alertas, notificador, metricas,
                TransactionalOperator.create(tm), clock, new EscalamientoProperties(Duration.ofSeconds(30), 50, true));

        critico = Paciente.registrar(UUID.randomUUID(), "Juan Crítico", 60,
                new SignosVitales(130, 180, 110, 97, new BigDecimal("36.8"), 8, 15), "Dolor torácico", NivelTriaje.CRITICO, 5, T0);

        when(auditoria.registrar(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(publicador.publicar(any())).thenReturn(Mono.empty());
        when(alertas.guardar(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(alertas.actualizar(any())).thenAnswer(inv -> Mono.just(inv.getArgument(0)));
        when(notificador.notificar(any())).thenReturn(Mono.just(true));
    }

    @Test
    void escalaRegistraAuditoriaPublicaEventoYNotifica() {
        Instant ahora = clock.instant();
        when(pacientes.buscarConSlaVencido(ahora, 50)).thenReturn(Flux.just(critico));
        when(pacientes.marcarEscalado(critico.id(), ahora)).thenReturn(Mono.just(critico.conEscalado(ahora)));

        StepVerifier.create(service.escalarPacientesVencidos())
                .assertNext(p -> assertThat(p.escalado()).isTrue())
                .verifyComplete();

        verify(auditoria).registrar(org.mockito.ArgumentMatchers.argThat(r -> r.tipoEvento() == TipoEvento.PACIENTE_ESCALADO
                && r.pacienteId().equals(critico.id()) && r.detalle().contains("esperando 7 min")));
        verify(publicador).publicar(org.mockito.ArgumentMatchers.argThat(e -> e.tipo() == TipoEvento.PACIENTE_ESCALADO && e.escalado()));
        verify(alertas).guardar(any());
        verify(notificador).notificar(org.mockito.ArgumentMatchers.argThat(a -> a.minutosEsperando() == 7 && a.nivel() == NivelTriaje.CRITICO));
        verify(alertas).actualizar(org.mockito.ArgumentMatchers.argThat(a -> a.estadoEntrega() == AlertaEscalamiento.EstadoEntrega.ENTREGADA));
        verify(metricas).escalamiento(NivelTriaje.CRITICO);
        verify(metricas).alertaEntregada(true);
    }

    @Test
    @DisplayName("RN-03: si el UPDATE condicional no afecta filas, no hay auditoría, evento ni alerta")
    void idempotente() {
        Instant ahora = clock.instant();
        when(pacientes.buscarConSlaVencido(ahora, 50)).thenReturn(Flux.just(critico));
        when(pacientes.marcarEscalado(critico.id(), ahora)).thenReturn(Mono.empty());

        StepVerifier.create(service.escalarPacientesVencidos()).verifyComplete();

        verify(auditoria, never()).registrar(any());
        verify(publicador, never()).publicar(any());
        verify(alertas, never()).guardar(any());
        verify(notificador, never()).notificar(any());
        verify(metricas, never()).escalamiento(any());
    }

    @Test
    @DisplayName("un fallo del canal de alertas no impide el escalamiento y queda registrado como FALLIDA")
    void falloDeAlertaNoRompeElEscalamiento() {
        Instant ahora = clock.instant();
        when(pacientes.marcarEscalado(critico.id(), ahora)).thenReturn(Mono.just(critico.conEscalado(ahora)));
        when(notificador.notificar(any())).thenReturn(Mono.error(new IllegalStateException("webhook caído")));

        StepVerifier.create(service.escalar(critico.id(), ahora))
                .assertNext(p -> assertThat(p.escalado()).isTrue())
                .verifyComplete();

        verify(alertas).actualizar(org.mockito.ArgumentMatchers.argThat(a -> a.estadoEntrega() == AlertaEscalamiento.EstadoEntrega.FALLIDA));
        verify(metricas).alertaEntregada(false);
    }

    @Test
    @DisplayName("un error en un paciente no interrumpe a los demás")
    void errorAisladoPorPaciente() {
        Instant ahora = clock.instant();
        Paciente otro = Paciente.registrar(UUID.randomUUID(), "Otra Paciente", 30, critico.signosVitales(), "Disnea", NivelTriaje.URGENTE, 10, T0);
        when(pacientes.buscarConSlaVencido(ahora, 50)).thenReturn(Flux.just(critico, otro));
        when(pacientes.marcarEscalado(eq(critico.id()), any())).thenReturn(Mono.error(new RuntimeException("db timeout")));
        when(pacientes.marcarEscalado(eq(otro.id()), any())).thenReturn(Mono.just(otro.conEscalado(ahora)));

        StepVerifier.create(service.escalarPacientesVencidos())
                .assertNext(p -> assertThat(p.id()).isEqualTo(otro.id()))
                .verifyComplete();

        verify(metricas, times(1)).escalamiento(NivelTriaje.URGENTE);
    }
}
