package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.Paciente;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

public interface PacienteRepository {

    Mono<Paciente> guardar(Paciente paciente);

    Mono<Paciente> actualizar(Paciente paciente);

    Mono<Paciente> buscarPorId(UUID id);

    /** Pacientes en estado REGISTRADO, no escalados, cuyo SLA ya venció en {@code ahora}. */
    Flux<Paciente> buscarConSlaVencido(Instant ahora, int limite);

    /**
     * Marca el paciente como escalado de forma atómica e idempotente (RN-03):
     * solo tiene efecto si sigue en REGISTRADO y aún no ha sido escalado.
     *
     * @return el paciente ya escalado, o vacío si otra instancia lo escaló antes o cambió de estado.
     */
    Mono<Paciente> marcarEscalado(UUID id, Instant ahora);
}
