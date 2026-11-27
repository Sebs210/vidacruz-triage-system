package com.vidacruz.triage.infrastructure.persistence;

import com.vidacruz.triage.application.port.out.AuditoriaRepository;
import com.vidacruz.triage.domain.model.RegistroAuditoria;
import org.springframework.data.domain.Sort;
import org.springframework.data.r2dbc.core.R2dbcEntityTemplate;
import org.springframework.data.relational.core.query.Criteria;
import org.springframework.data.relational.core.query.Query;
import org.springframework.stereotype.Repository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** Solo inserta y consulta. El trigger {@code trg_auditoria_inmutable} impide UPDATE/DELETE en la base de datos. */
@Repository
class AuditoriaR2dbcAdapter implements AuditoriaRepository {

    private final R2dbcEntityTemplate template;

    AuditoriaR2dbcAdapter(R2dbcEntityTemplate template) {
        this.template = template;
    }

    @Override
    public Mono<RegistroAuditoria> registrar(RegistroAuditoria registro) {
        return template.insert(AuditoriaEntity.desde(registro)).map(AuditoriaEntity::aDominio);
    }

    @Override
    public Flux<RegistroAuditoria> buscarPorPaciente(UUID pacienteId) {
        return template.select(
                        Query.query(Criteria.where("paciente_id").is(pacienteId)).sort(Sort.by("timestamp").ascending()),
                        AuditoriaEntity.class)
                .map(AuditoriaEntity::aDominio);
    }
}
