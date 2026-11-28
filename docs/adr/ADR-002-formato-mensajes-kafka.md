# ADR-002 — Formato de mensajes en `triaje.eventos`: JSON versionado, clave por paciente

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

Kafka integra ambos servicios con cuatro eventos (`paciente_registrado`, `paciente_en_consulta`, `paciente_alta`,
`paciente_escalado`). El formato es libre pero debe documentarse. Necesitamos: orden por paciente, evolución
compatible, facilidad de inspección y consumidores idempotentes.

## Decisión

- **JSON UTF-8** con un sobre común (`eventoId`, `tipo`, `version`, `origen`, `ocurridoEn`) y un objeto `paciente`
  con la proyección mínima que necesitan los consumidores (`id`, `nivel`, `slaMinutos`, `estadoAnterior`,
  `estadoNuevo`, `escalado`). Contrato completo en [`docs/eventos.md`](../eventos.md).
- **Clave de partición = `pacienteId`** → todos los eventos de un paciente caen en la misma partición y se consumen
  en orden (registro → consulta → alta).
- **Headers** `evento-id`, `tipo-evento` y `content-type` para enrutar/filtrar sin deserializar el cuerpo.
- **Versionado explícito** (`version: 1`): los cambios aditivos no incrementan versión; los incompatibles sí, y los
  consumidores ignoran campos desconocidos.
- **Semántica at-least-once** (ver ADR-003): `eventoId` (UUID) permite deduplicar; la vista del asistente es
  idempotente por construcción (hash paciente → nivel), así que ni siquiera necesita deduplicar.
- **Topic con 3 particiones**, creado por `KafkaAdmin` al arrancar si no existe; la replicación la fija el clúster.

## Alternativas consideradas

- *Avro/Protobuf + Schema Registry*: mejor gobernanza de esquemas, pero añade un componente más (registry) al
  compose y a Azure para un único topic con cuatro eventos. Se deja como evolución natural si crecen los consumidores.
- *Un topic por tipo de evento*: rompería el orden por paciente entre tipos distintos.
- *Evento "gordo" con todo el paciente (nombre, signos vitales)*: datos clínicos sensibles circulando por el bus sin
  necesidad; se publica solo lo que la vista necesita (minimización de datos).

## Consecuencias

- Inspección trivial (`kafka-console-consumer`), sin tooling extra (+).
- Sin validación de esquema en el broker: la protección está en los tests de contrato de ambos lados (±).
