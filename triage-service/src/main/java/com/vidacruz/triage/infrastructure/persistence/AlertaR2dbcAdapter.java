package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.application.port.out.AlertaRepository;
import com.vidacruz.triage.domain.model.AlertaEscalamiento;
import org.springframework.data.domain.Sort;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

@Repository
class AlertaR2dbcAdapter implements AlertaRepository {

    private final R2dbcEntityTemplate template;

    AlertaR2dbcAdapter(R2dbcEntityTemplate template) {
        this.template = template;
    }

    @Override
    public Mono<AlertaEscalamiento> guardar(AlertaEscalamiento alerta) {
        return template.insert(AlertaEntity.desde(alerta)).map(AlertaEntity::aDominio);
    }

    @Override
    public Mono<AlertaEscalamiento> actualizar(AlertaEscalamiento alerta) {
        return template.update(AlertaEntity.desde(alerta)).map(AlertaEntity::aDominio);
    }

    @Override
    public Mono<AlertaEscalamiento> buscarPorId(UUID id) {
        return template.selectOne(Query.query(Criteria.where("id").is(id)), AlertaEntity.class).map(AlertaEntity::aDominio);
    }

    @Override
    public Flux<AlertaEscalamiento> buscarPendientesDeAtencion() {
        return template.select(
                        Query.query(Criteria.where("atendida_en").isNull()).sort(Sort.by("creada_en").ascending()),
                        AlertaEntity.class)
                .map(AlertaEntity::aDominio);
    }
}
