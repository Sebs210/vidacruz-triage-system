# ADR-003 — Publicación de eventos con Outbox transaccional y relé reactivo

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

Cada cambio de estado debe persistir el paciente, la auditoría (RN-04) **y** publicar un evento. Publicar
directamente a Kafka dentro del caso de uso crea el problema clásico de doble escritura: si Kafka falla después del
commit se pierde el evento; si la transacción falla después de publicar, se emite un evento falso. Además el
enunciado exige que el triaje nunca dependa de la disponibilidad de otros componentes.

## Decisión

- La transacción R2DBC del caso de uso inserta el evento serializado en la tabla `evento_outbox`
  (`OutboxPublicadorEventos`). Paciente + auditoría + evento son **atómicos**.
- Un **relé reactivo** (`OutboxRelay`, `SmartLifecycle`) toma lotes pendientes con
  `SELECT … FOR UPDATE SKIP LOCKED`, los envía con `reactor-kafka` (`KafkaSender`, productor idempotente,
  `acks=all`) y marca `publicado_en` en la misma transacción. Con varias réplicas, `SKIP LOCKED` evita que dos relés
  tomen el mismo lote.
- El relé se dispara por **intervalo (1 s)** y además **inmediatamente tras cada commit** mediante un
  `TransactionSynchronization.afterCommit` que emite en un `Sinks.Many` (latencia típica < 100 ms).
- Semántica **at-least-once**: si el proceso cae entre el envío y el commit del outbox, el evento se reenvía;
  los consumidores son idempotentes (ADR-002).
- Si Kafka está caído, la API de triaje sigue respondiendo; los eventos se acumulan en el outbox (`intentos`,
  `ultimo_error`) y se publican al recuperarse. `/actuator/health/readiness` sí reporta Kafka DOWN para que la
  plataforma lo vea.

## Alternativas consideradas

- *Publicar en `doOnSuccess` tras el commit*: simple, pero pierde eventos ante fallos de Kafka y no es atómico.
- *Debezium / CDC sobre la tabla outbox*: la opción canónica a gran escala; añade Kafka Connect + conector a la
  infraestructura, excesivo para esta entrega. El esquema de la tabla es compatible con migrar a CDC después.
- *Transacciones Kafka + exactly-once*: no cubren la escritura en PostgreSQL; seguiría haciendo falta el outbox.

## Consecuencias

- Consistencia garantizada entre estado, auditoría y eventos; el triaje es autónomo ante caídas de Kafka (+).
- Latencia de publicación de milisegundos a 1 s; una tabla más y un proceso de fondo que monitorizar (±).
