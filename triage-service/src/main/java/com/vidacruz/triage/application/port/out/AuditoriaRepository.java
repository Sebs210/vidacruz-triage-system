package com.vidacruz.triage.application.port.out;

import com.vidacruz.triage.domain.model.RegistroAuditoria;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** Puerto de auditoría clínica (RN-04). Solo escritura e lectura: no existe operación de borrado. */
public interface AuditoriaRepository {

    Mono<RegistroAuditoria> registrar(RegistroAuditoria registro);

    Flux<RegistroAuditoria> buscarPorPaciente(UUID pacienteId);
}
