package com.vidacruz.triage.infrastructure.persistence;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/** Fila del outbox transaccional. {@code clave} es la clave de partición Kafka (id del paciente). */
@Table("evento_outbox")
record EventoOutboxEntity(
        @Id UUID id,
        String tipo,
        String clave,
        String payload,
        Instant creadoEn,
        Instant publicadoEn,
        int intentos,
        String ultimoError) {
}
