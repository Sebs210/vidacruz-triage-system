# ADR-001 — Descomposición en dos microservicios con arquitectura hexagonal

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

El enunciado exige al menos dos microservicios reactivos (Triage y Asistente Clínico) y deja la descomposición
adicional y la organización interna a criterio del candidato. Los dos dominios tienen ciclos de vida, cargas y
dependencias externas muy distintas: el triaje es transaccional y crítico (nunca puede depender del asistente);
el asistente depende de un proveedor de IA externo y de un corpus documental.

## Decisión

1. **Exactamente dos servicios**, sin descomposición adicional:
   - `triage-service`: registro, clasificación (RN-01), estados (RF-02), SLA/escalamiento (RF-03), auditoría (RN-04),
     reporte (RF-05) y alertas (RF-06). Es el único *productor* de `triaje.eventos`.
   - `asistente-service`: RAG sobre protocolos (RF-04 A) y vista de la urgencia reconstruida desde Kafka (RF-04 B).
     Es *consumidor* de `triaje.eventos` y nunca llama a la API de triaje.
2. **Arquitectura hexagonal por servicio** (`domain` → `application` → `infrastructure`):
   - `domain`: modelo y reglas puras (sin Spring). `ClasificadorTriaje`, máquina de estados, invariante RN-05.
   - `application`: casos de uso (puertos de entrada) y puertos de salida (repositorios, publicador, notificador, LLM).
   - `infrastructure`: adaptadores R2DBC, Kafka, Redis, Spring AI, web, seguridad y observabilidad.
3. **Monorepo Maven multimódulo** con un POM padre que fija versiones; sin módulo compartido de contratos.
4. **Una base de datos por servicio** (`triage`, `asistente`) en el mismo servidor PostgreSQL: aislamiento lógico y
   de credenciales, sin pagar dos servidores.

## Alternativas consideradas

- *Separar el monitor de SLA o el reporte en servicios propios*: añadiría coordinación distribuida (quién escala a quién)
  sin beneficio con 12 salas; el monitor ya es seguro con múltiples réplicas gracias al `UPDATE` condicional (RN-03).
- *Módulo `contracts` compartido para el evento Kafka*: acopla despliegues; se prefirió duplicar un DTO pequeño y
  documentar el contrato versionado en `docs/eventos.md` (cada servicio es dueño de su copia).
- *Llamadas HTTP del asistente al triaje para el estado de la urgencia*: prohibido por el enunciado y crearía
  dependencia de disponibilidad; la proyección por eventos es más resiliente.

## Consecuencias

- El triaje funciona aunque el asistente, Redis o el proveedor de IA estén caídos (+).
- La vista del asistente es eventualmente consistente (segundos) respecto al triaje; aceptable para un tablero (±).
- Hay código de infraestructura duplicado (API key, correlación, health de Kafka) a cambio de autonomía de despliegue (±).
