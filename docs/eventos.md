# Contrato de eventos — topic `triaje.eventos`

Productor: `triage-service` (vía outbox, ADR-003). Consumidores: `asistente-service` (vista de urgencias) y cualquier
futuro suscriptor. Formato: JSON UTF-8 (ADR-002).

| Propiedad Kafka | Valor |
|---|---|
| Topic | `triaje.eventos` (configurable, `TRIAGE_TOPIC_EVENTOS`) |
| Particiones | 3 (creado por el servicio si no existe) |
| Clave | `pacienteId` (UUID como texto) → orden garantizado por paciente |
| Headers | `evento-id` (UUID), `tipo-evento`, `content-type: application/json` |
| Semántica | at-least-once; deduplicar por `eventoId` si el consumidor no es idempotente |

## Sobre del mensaje (`version: 1`)

```json
{
  "eventoId": "0f7a6a0e-3f2b-4b45-9a7b-1d2f0a9c1234",
  "tipo": "paciente_registrado",
  "version": 1,
  "origen": "triage-service",
  "ocurridoEn": "2026-11-27T15:04:05.123Z",
  "paciente": {
    "id": "d00a387b-08f6-48e4-b9ce-f39d0589c107",
    "nivel": "CRITICO",
    "slaMinutos": 5,
    "estadoAnterior": null,
    "estadoNuevo": "REGISTRADO",
    "escalado": false
  }
}
```

| Campo | Tipo | Descripción |
|---|---|---|
| `eventoId` | UUID | Identificador único del evento (idempotencia) |
| `tipo` | enum | `paciente_registrado` · `paciente_en_consulta` · `paciente_alta` · `paciente_escalado` |
| `version` | int | Versión del contrato; cambios incompatibles la incrementan |
| `origen` | string | Servicio productor |
| `ocurridoEn` | ISO 8601 | Instante del hecho de negocio (no del envío) |
| `paciente.id` | UUID | Paciente |
| `paciente.nivel` | enum | `CRITICO` · `URGENTE` · `URGENTE_2` · `NO_URGENTE` · `NO_URGENTE_2` |
| `paciente.slaMinutos` | int | SLA vigente para ese paciente (RN-02, fijado al registrarse) |
| `paciente.estadoAnterior` | enum/null | `null` en el registro |
| `paciente.estadoNuevo` | enum | `REGISTRADO` · `EN_CONSULTA` · `ALTA` (en `paciente_escalado` es igual al anterior) |
| `paciente.escalado` | bool | Flag persistente de escalamiento |

## Eventos

| Tipo | Cuándo | `estadoAnterior` → `estadoNuevo` |
|---|---|---|
| `paciente_registrado` | RF-01, tras clasificar | `null` → `REGISTRADO` |
| `paciente_en_consulta` | RF-02, transición válida | `REGISTRADO` → `EN_CONSULTA` |
| `paciente_alta` | RF-02, transición válida (directa o desde consulta) | `REGISTRADO`/`EN_CONSULTA` → `ALTA` |
| `paciente_escalado` | RF-03, una sola vez por paciente (RN-03) | `REGISTRADO` → `REGISTRADO`, `escalado: true` |

## Reglas para consumidores

- Ignorar campos desconocidos (evolución aditiva).
- Tratar `tipo` desconocido como no-op con log, nunca como error fatal.
- Un paciente está **activo** mientras su último `estadoNuevo` ≠ `ALTA`. La vista del asistente aplica
  `HSET urgencias:activos <pacienteId> <nivel>` para cualquier evento no-alta y `HDEL` para `paciente_alta`:
  aplicar el mismo evento dos veces produce el mismo estado.
- Mensajes no deserializables se registran y se confirman (ack) para no bloquear la partición.

## Minimización de datos

El evento **no** transporta nombre, edad, signos vitales ni queja principal: no son necesarios para ninguna
proyección actual y son datos clínicos sensibles. Si un consumidor futuro los necesita, deberá consultarlos
al servicio de triaje con autenticación, no leerlos del bus.
