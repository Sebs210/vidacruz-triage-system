# ADR-005 — Alertas de escalamiento al equipo médico (RF-06)

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

RF-06 pide alertar al equipo médico cuando un paciente es escalado, sin fijar canal, formato ni tecnología.
Lo que sí está claro del contexto: hay 12 salas con equipos distintos, los médicos "deciden rápido", hoy no hay
trazabilidad, y el escalamiento ya es idempotente y auditado (RN-03/RN-04). La alerta no puede perderse, no puede
duplicarse y nunca puede impedir el escalamiento.

## Supuestos

1. VidaCruz no nos ha dicho qué herramienta usa el equipo médico (Teams, Slack, busca, SMS, tablero de sala).
   Cualquier integración concreta es una apuesta; lo que no es una apuesta es que **necesitan un registro de
   alertas pendientes y poder confirmar que las atendieron**.
2. La alerta debe llegar a alguien aunque el canal externo falle.
3. Un escalamiento = una alerta (idempotencia heredada de RN-03).

## Decisión: alerta persistida + dos canales de entrega + acuse

1. **Alerta persistida** (`alerta_escalamiento`) en la **misma transacción** que el escalamiento: nunca se pierde,
   aunque el proceso muera un milisegundo después. Incluye severidad (P1–P4 según nivel), minutos de espera y SLA.
2. **Canal mínimo garantizado: log estructurado** con marker `ALERTA_ESCALAMIENTO` y campos (`alertaId`,
   `pacienteId`, `nivel`, `severidad`, `sala`…). En Azure llega a Log Analytics, donde una regla de alerta puede
   enviar correo/SMS/Teams/PagerDuty **sin tocar el código**. Funciona desde el primer día en cualquier entorno.
3. **Canal configurable: webhook HTTP** (`ALERTAS_WEBHOOK_URL`). El payload lleva `text` (compatible directo con
   *incoming webhooks* de Slack y Teams) más campos estructurados. Entrega no bloqueante con `WebClient`, timeout
   3 s, 3 reintentos con backoff y circuit breaker Resilience4j. Si falla, la alerta queda `FALLIDA` y sigue
   visible en la bandeja. La entrega ocurre **fuera** de la transacción: el escalamiento ya está confirmado.
4. **Bandeja y acuse para el equipo médico** (API):
   - `GET /triage/alertas/pendientes` — alertas no atendidas, de más antigua a más reciente.
   - `POST /triage/alertas/{id}/atender` `{ "atendidaPor": "dra.gomez" }` — acuse idempotente (quién y cuándo).
   Esto cierra el ciclo de trazabilidad que el enunciado echa en falta: no solo "se avisó", sino "quién lo atendió".
5. **Métrica** `triage_alertas_total{entregada}` para alertar sobre el propio canal de alertas.

## Alternativas consideradas

- *Solo un evento `paciente_escalado` en Kafka*: ya existe, pero "publicar en un topic" no es alertar a nadie; se
  mantiene como punto de extensión para futuros consumidores (p. ej. un servicio de notificaciones).
- *Correo/SMS (Azure Communication Services)*: requiere dominio/número verificados y datos de contacto del personal
  que no tenemos; encaja detrás del webhook o de la regla de Log Analytics.
- *Push a un tablero en tiempo real (SSE/WebSocket)*: no hay frontend en el alcance; la bandeja REST permite
  construirlo después.

## Consecuencias

- Cero configuración para tener alertas útiles (log + bandeja); un valor de entorno para integrarlas con el chat
  corporativo (+).
- El equipo médico debe adoptar el acuse para que la bandeja refleje la realidad; sin acuse, las alertas se
  acumulan como pendientes (±).
