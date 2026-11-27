package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.application.port.out.PacienteRepository;
import com.vidacruz.triage.domain.model.Paciente;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

@Repository
class PacienteR2dbcAdapter implements PacienteRepository {

    private static final String SQL_SLA_VENCIDO = """
            SELECT * FROM paciente
            WHERE estado = 'REGISTRADO'
              AND escalado = FALSE
              AND fecha_registro + make_interval(mins => sla_minutos) <= :ahora
            ORDER BY fecha_registro
            LIMIT :limite
            """;

    /** UPDATE condicional: garantiza una única escalada por paciente aunque corran varias instancias (RN-03). */
    private static final String SQL_MARCAR_ESCALADO = """
            UPDATE paciente
            SET escalado = TRUE, fecha_escalado = :ahora
            WHERE id = :id
              AND estado = 'REGISTRADO'
              AND escalado = FALSE
            RETURNING *
            """;

    private final R2dbcEntityTemplate template;
    private final DatabaseClient client;

    PacienteR2dbcAdapter(R2dbcEntityTemplate template, DatabaseClient client) {
        this.template = template;
        this.client = client;
    }

    @Override
    public Mono<Paciente> guardar(Paciente paciente) {
        return template.insert(PacienteEntity.desde(paciente)).map(PacienteEntity::aDominio);
    }

    @Override
    public Mono<Paciente> actualizar(Paciente paciente) {
        return template.update(PacienteEntity.desde(paciente)).map(PacienteEntity::aDominio);
    }

    @Override
    public Mono<Paciente> buscarPorId(UUID id) {
        return template.selectOne(
                org.springframework.data.relational.core.query.Query.query(
                        org.springframework.data.relational.core.query.Criteria.where("id").is(id)),
                PacienteEntity.class).map(PacienteEntity::aDominio);
    }

    @Override
    public Flux<Paciente> buscarConSlaVencido(Instant ahora, int limite) {
        return client.sql(SQL_SLA_VENCIDO)
                .bind("ahora", ahora)
                .bind("limite", limite)
                .map((row, meta) -> template.getConverter().read(PacienteEntity.class, row, meta))
                .all()
                .map(PacienteEntity::aDominio);
    }

    @Override
    public Mono<Paciente> marcarEscalado(UUID id, Instant ahora) {
        return client.sql(SQL_MARCAR_ESCALADO)
                .bind("id", id)
                .bind("ahora", ahora)
                .map((row, meta) -> template.getConverter().read(PacienteEntity.class, row, meta))
                .one()
                .map(PacienteEntity::aDominio);
    }
}
