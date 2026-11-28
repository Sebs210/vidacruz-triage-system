# VidaCruz — Sistema de triaje digital con asistente clínico

Backend reactivo para las 12 salas de urgencias de VidaCruz: clasifica pacientes con reglas clínicas objetivas,
vigila los tiempos de atención y escala automáticamente, deja auditoría clínica inmutable, alerta al equipo médico
y ofrece un asistente de protocolos con IA generativa que **nunca inventa contenido**.

| | |
|---|---|
| Stack | Java 21 · Spring Boot 3.5 · Spring WebFlux · Project Reactor · R2DBC/PostgreSQL · Kafka (reactor-kafka) · Redis · Spring AI + Azure OpenAI · pgvector · Resilience4j · Micrometer/OpenTelemetry · Testcontainers |
| Servicios | `triage-service` (:8081) · `asistente-service` (:8082) |
| Despliegue | Docker Compose (local) · Azure Container Apps (producción de referencia) · manifests Kubernetes para AKS |
| **URL en Azure** | triage: [https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io](https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness) · asistente: [https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io](https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness) — las API keys se entregan por canal privado al evaluador (ver [Despliegue en Azure](#despliegue-en-azure)) |

---

## Índice

1. [Ejecución local en un comando](#ejecución-local-en-un-comando)
2. [Recorrido rápido por la API](#recorrido-rápido-por-la-api)
3. [Arquitectura](#arquitectura)
4. [Requerimientos y dónde están resueltos](#requerimientos-y-dónde-están-resueltos)
5. [Decisiones clave (ADR)](#decisiones-clave-adr)
6. [Seguridad](#seguridad)
7. [Observabilidad](#observabilidad)
8. [Tests](#tests)
9. [Despliegue en Azure](#despliegue-en-azure)
10. [Supuestos](#supuestos)

---

## Ejecución local en un comando

Requisitos: Docker Desktop (o Docker Engine + Compose v2). No hace falta Java ni Maven en la máquina: las imágenes
se construyen en etapas multi-stage.

```bash
cp .env.example .env            # rellenar AZURE_OPENAI_API_KEY y AZURE_OPENAI_ENDPOINT
docker compose up --build       # PostgreSQL+pgvector, Kafka, Redis, triage-service, asistente-service
```

Listo cuando ambos reportan `UP`:

```bash
curl -s localhost:8081/actuator/health/readiness
curl -s localhost:8082/actuator/health/readiness   # incluye "corpus": indexado en Azure OpenAI al arrancar
```

Las API keys de desarrollo están en `.env.example` (`dev-triage-key`, `dev-asistente-key`). Para ver el
escalamiento en segundos, en `.env` pon por ejemplo `TRIAGE_SLA_CRITICO=1m` y `TRIAGE_ESCALAMIENTO_INTERVALO=10s`.

Trazas distribuidas (bonus): `OTEL_EXPORTER_OTLP_ENABLED=true` en `.env` y
`docker compose --profile observabilidad up` → Jaeger en http://localhost:16686.

## Recorrido rápido por la API

```bash
T="X-API-Key: dev-triage-key"; A="X-API-Key: dev-asistente-key"

# RF-01 registrar y clasificar (E1 → CRITICO, SLA 5 min)
curl -s -X POST localhost:8081/triage/pacientes -H "$T" -H 'Content-Type: application/json' -d '{
  "nombreCompleto":"Juan Pérez","edad":58,"frecuenciaCardiaca":130,"presionSistolica":180,"presionDiastolica":110,
  "spo2":97,"temperatura":36.8,"dolor":8,"gcs":15,"quejaPrincipal":"Dolor torácico"}'
# → 201 {"id":"…","nivel":"CRITICO","slaMinutos":5,"estado":"REGISTRADO","fechaRegistro":"…", "flags":{"escalado":false,"slaVencido":false}, …}

# RF-02 estados (REGISTRADO → EN_CONSULTA → ALTA); ALTA → EN_CONSULTA responde 409 con las transiciones permitidas
curl -s -X PATCH localhost:8081/triage/pacientes/{id}/estado -H "$T" -H 'Content-Type: application/json' -d '{"estado":"EN_CONSULTA"}'
curl -s localhost:8081/triage/pacientes/{id} -H "$T"        # datos, flags, tiempoEnEstadoActual y auditoría

# RF-03/RF-06 escalamiento automático → alertas pendientes y acuse del equipo médico
curl -s localhost:8081/triage/alertas/pendientes -H "$T"
curl -s -X POST localhost:8081/triage/alertas/{alertaId}/atender -H "$T" -H 'Content-Type: application/json' -d '{"atendidaPor":"dra.gomez"}'

# RF-05 reporte por hora (SQL avanzado)
curl -s "localhost:8081/triage/reportes/operacion?desde=2026-11-27T00:00:00Z&hasta=2026-11-28T00:00:00Z" -H "$T"

# RF-04 A asistente clínico (RAG con citas obligatorias)
curl -s -X POST localhost:8082/asistente/consulta -H "$A" -H 'Content-Type: application/json' \
  -d '{"pregunta":"¿Cuáles son las medidas iniciales ante una crisis hipertensiva?"}'
# → {"respuesta":"Reconfirmar la presión arterial tras 5 minutos de reposo. …","fuentes":[{"protocolo":"PROTO-001","seccion":"Medidas iniciales"}],"tipo":"CON_PROTOCOLO"}
curl -s -X POST localhost:8082/asistente/consulta -H "$A" -H 'Content-Type: application/json' \
  -d '{"pregunta":"¿Cuál es el tratamiento de primera línea para la diabetes tipo 2?"}'
# → {"respuesta":"No existe un protocolo disponible en el corpus oficial …","fuentes":[],"tipo":"SIN_PROTOCOLO"}

# RF-04 B estado de la urgencia (reconstruido desde Kafka, persistido en Redis)
curl -s localhost:8082/asistente/estado-urgencias -H "$A"
# → {"activosPorNivel":{"CRITICO":1,"URGENTE":0,…},"totalActivos":1,"ultimoEvento":"…","eventosProcesados":3}
```

Los errores siguen RFC 9457 (`application/problem+json`) e incluyen `correlationId`
(el mismo valor viaja en el header `X-Correlation-Id` y en los logs).

## Arquitectura

```mermaid
flowchart LR
    R[Recepción / médicos / tableros] -->|X-API-Key| TA
    R -->|X-API-Key| AA

    subgraph triage["triage-service (WebFlux :8081)"]
        TA[API REST] --> TC[Clasificación RN-01 · estados RF-02]
        TS[Monitor SLA reactivo] --> TAL[Alertas RF-06]
        TO[Relé outbox]
    end
    subgraph asistente["asistente-service (WebFlux :8082)"]
        AA[API REST] --> RAG[RAG 3 barreras + circuit breaker]
        KC[Consumidor Kafka]
    end

    TC -->|tx: paciente + auditoría + outbox| PG[(PostgreSQL\ntriage · asistente/pgvector)]
    TS --> PG
    TO --> PG
    TO --> K[[Kafka triaje.eventos]]
    K --> KC --> RD[(Redis vista urgencias)]
    AA --> RD
    RAG --> PG
    RAG --> AOAI[Azure OpenAI]
    TAL --> WH[Webhook Slack/Teams + log estructurado]
```

Diagramas de secuencia, flujo del RAG y estructura hexagonal: [`docs/arquitectura.md`](docs/arquitectura.md).
Contrato de eventos: [`docs/eventos.md`](docs/eventos.md).

**Dos microservicios, arquitectura hexagonal** (`domain` → `application` → `infrastructure`), un monorepo Maven.
El triaje es el único productor de `triaje.eventos`; el asistente reconstruye su vista consumiendo el topic y
**nunca** llama a la API de triaje. El triaje no depende del asistente ni del proveedor de IA.

### Programación reactiva sin bloqueos

- Persistencia 100 % R2DBC (incluido pgvector y el SQL del reporte); Flyway solo en el arranque.
- Kafka con `reactor-kafka`: `KafkaSender` idempotente (`acks=all`) y `KafkaReceiver` con backpressure real y ack por registro.
- LLM: chat por **streaming** (SDK async de Azure, no bloqueante); embeddings (cliente síncrono) en `boundedElastic`.
- Monitor de SLA y relé del outbox con `Flux.interval + concatMap(…, 1)`: sin `@Scheduled`, sin solapamientos, sin hilos bloqueados.
- Transacciones reactivas (`@Transactional` / `TransactionalOperator`) que agrupan paciente + auditoría + evento (outbox).

## Requerimientos y dónde están resueltos

| Req. | Resumen | Implementación | Test |
|---|---|---|---|
| RF-01 | Registro, validación 400 por campo, clasificación RN-01, evento | `RegistrarPacienteRequest` (Bean Validation + regla cruzada), `ClasificadorTriaje`, `PacienteService` | `ClasificadorTriajeTest` (E1–E6 y límites), `PacientesApiIT` |
| RF-02 | Estados, 409 descriptivo, auditoría, eventos, GET con flags y tiempo en estado | `EstadoPaciente`, `Paciente.transicionarA`, `PacienteController` | `PacienteTest`, `PacientesApiIT.flujoDeEstados` |
| RF-03 | Monitor configurable, flag ESCALADO, evento, auditoría, RN-03 | `MonitorSla`, `EscalamientoService`, `UPDATE … WHERE escalado=false` | `EscalamientoIT`, `EscalamientoServiceTest` |
| RF-04 A | RAG con citas, sin alucinación, aviso sin protocolo | `AsistenteClinicoService` (3 barreras), `SpringAiGenerador`, `FragmentoR2dbcAdapter` | `AsistenteClinicoServiceTest`, `AsistenteIT` (consultas 1–3) |
| RF-04 B | Estado de urgencias desde Kafka → Redis | `ConsumidorEventosTriaje`, `VistaUrgenciasRedisAdapter` | `EstadoUrgenciasIT` |
| RF-05 | Reporte por hora con SQL avanzado | `ReporteOperacionR2dbcAdapter`: CTE, subconsulta correlacionada, `COUNT FILTER`, `PERCENTILE_CONT`, `ROW_NUMBER`/`RANK OVER` | `ReporteOperacionIT` |
| RF-06 | Alertas al equipo médico (abierto) | Alerta persistida + log estructurado + webhook (retry/CB) + bandeja y acuse — [ADR-005](docs/adr/ADR-005-alertas-equipo-medico.md) | `EscalamientoIT`, `EscalamientoServiceTest` |
| RN-04 | Auditoría inmutable | Tabla append-only con trigger que rechaza `UPDATE/DELETE`; sin endpoint de borrado | `EscalamientoIT.auditoriaInmutable` |
| RN-05 | Anti-alucinación | Umbral de similitud (calibrado), prompt JSON restringido, validación de citas contra fragmentos recuperados | `AsistenteClinicoServiceTest`, `AsistenteIT.fuenteInventada` |
| Resiliencia | Circuit breaker sobre el LLM → 503 modo degradado | Resilience4j `llm` + timeouts; `ManejadorErrores` | `AsistenteIT.modoDegradado` |
| Kafka | Topic `triaje.eventos`, 4 eventos, formato documentado | Outbox transaccional + relé ([ADR-003](docs/adr/ADR-003-outbox-transaccional.md)), [`docs/eventos.md`](docs/eventos.md) | `PacientesApiIT`, `EstadoUrgenciasIT` |

### Reporte de operación (RF-05) — SQL

Todo el agregado ocurre en PostgreSQL (`ReporteOperacionR2dbcAdapter`):

- CTE `pacientes_rango` con **subconsulta correlacionada** sobre `auditoria_clinica` para obtener la primera entrada a consulta.
- CTE `esperas` con **window functions**: `ROW_NUMBER() OVER (PARTITION BY hora ORDER BY espera)` y `COUNT(...) OVER (PARTITION BY hora)`.
- Agregados con filtro: `COUNT(*) FILTER (WHERE nivel = 'CRITICO')`, `… FILTER (WHERE escalado)`.
- `AVG` y `PERCENTILE_CONT(0.95) WITHIN GROUP (ORDER BY espera_min)` para promedio y p95 (más un p95 por rango como contraste).
- `RANK() OVER (ORDER BY total_registrados DESC)` → `rankingVolumen` (hora pico = 1).

## Decisiones clave (ADR)

| ADR | Decisión |
|---|---|
| [ADR-001](docs/adr/ADR-001-descomposicion-servicios.md) | Dos servicios, hexagonal, una BD por servicio, sin módulo compartido de contratos |
| [ADR-002](docs/adr/ADR-002-formato-mensajes-kafka.md) | JSON versionado, clave por paciente, headers, minimización de datos |
| [ADR-003](docs/adr/ADR-003-outbox-transaccional.md) | Outbox transaccional + relé reactivo con `SKIP LOCKED`; at-least-once |
| [ADR-004](docs/adr/ADR-004-rag-vector-store.md) | Spring AI + Azure OpenAI; pgvector por R2DBC; tres barreras anti-alucinación; modo degradado |
| [ADR-005](docs/adr/ADR-005-alertas-equipo-medico.md) | RF-06: alerta persistida, log estructurado + webhook, bandeja y acuse |
| [ADR-006](docs/adr/ADR-006-seguridad-api-key.md) | API key por header, secretos por entorno, validación en DTO y en BD |
| [ADR-007](docs/adr/ADR-007-azure-container-apps.md) | Azure Container Apps como despliegue de referencia; manifests AKS equivalentes |

## Seguridad

- **Autenticación**: header `X-API-Key` en todos los endpoints de negocio (Spring Security WebFlux, comparación en
  tiempo constante). Claves con formato `nombre:clave[,…]` en `TRIAGE_API_KEYS` / `ASISTENTE_API_KEYS`; sin valor por defecto.
- **Sin credenciales en el repo**: `.env` ignorado; la key de Azure OpenAI solo por variable de entorno / secret.
- **Validación de entradas** en DTOs (rangos de RF-01, diastólica < sistólica, longitud de la pregunta) y `CHECK` en BD.
- **Errores sin fugas**: 500 genérico con `correlationId`; stack traces solo en logs.
- Contenedores sin root, filesystem de solo lectura en Kubernetes, capacidades eliminadas.

## Observabilidad

| Qué | Dónde |
|---|---|
| Probes | `/actuator/health/liveness`, `/actuator/health/readiness` (readiness incluye PostgreSQL, Kafka y, en el asistente, Redis y el indicador `corpus`) |
| Métricas (Prometheus) | `/actuator/prometheus`: `triage_clasificaciones_total{nivel}`, `triage_escalamientos_total{nivel}`, `triage_alertas_total{entregada}`, `asistente_consultas_total{resultado}`, `asistente_llm_latencia_seconds` (p50/p95/p99), `asistente_rag_fragmentos`, `asistente_vista_eventos_total{tipo}`, estado de circuit breakers |
| Logs | JSON estructurado (perfil `json`, Logstash encoder) con `traceId`, `spanId`, `correlationId`; alertas con marker `ALERTA_ESCALAMIENTO` |
| Trazas (bonus) | Micrometer Tracing + OpenTelemetry (OTLP); Jaeger en el compose con `--profile observabilidad` |

## Tests

```bash
mvn verify            # unitarios + integración (Testcontainers: PostgreSQL/pgvector, Kafka, Redis) + JaCoCo
```

| Módulo | Tests | Cubre |
|---|---|---|
| triage-service | 62 | E1–E6 y límites de RN-01, transiciones válidas/inválidas (409), validaciones 400, seguridad 401, escalamiento único con auditoría/evento/alerta, no escalar EN_CONSULTA/ALTA, auditoría inmutable, reporte SQL (promedio, p95, ranking), eventos Kafka reales |
| asistente-service | 16 | Tres barreras RN-05 (sin coincidencia sin alucinación, fuente inventada, JSON inválido), consultas 1–3 del enunciado contra pgvector real, circuit breaker → 503 y apertura del circuito, vista de urgencias desde Kafka → Redis con duplicados y mensajes inválidos |

El LLM está detrás de puertos (`GeneradorRespuestas`, `ProveedorEmbeddings`): en integración se sustituye por
dobles deterministas (`IaDePrueba`); los tests no consumen cuota ni dependen de red. El reloj (`java.time.Clock`)
se inyecta para vencer SLAs al instante.

## Despliegue en Azure

Despliegue de referencia en **Azure Container Apps** (ver [ADR-007](docs/adr/ADR-007-azure-container-apps.md)):

```bash
az login
infra/azure/deploy.sh      # idempotente: ACR (build en la nube), PostgreSQL Flexible Server + VECTOR,
                           # entorno ACA, Kafka y Redis internos, ambos servicios con probes y escalado
```

El script imprime las URLs públicas y las API keys generadas (guardadas como secrets de Container Apps).

| Servicio | URL |
|---|---|
| triage-service | https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io |
| asistente-service | https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io |
| Health | [https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness](https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness) · [https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness](https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/health/readiness) |
| Métricas | `https://triage-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/prometheus` · `https://asistente-service.icyrock-3e6ba5d8.eastus.azurecontainerapps.io/actuator/prometheus` |

Las API keys (header `X-API-Key`) de la instancia desplegada no se publican en el repositorio; se envían al evaluador junto con la entrega.
Para probar: reemplazar `localhost:8081`/`localhost:8082` por las URLs anteriores en el [recorrido por la API](#recorrido-rápido-por-la-api) o en [`docs/api.http`](docs/api.http).

Recursos creados por el script en el grupo `rg-vidacruz`: ACR, PostgreSQL Flexible Server B1ms (centralus, extensión `VECTOR`), Azure OpenAI (eastus),
entorno de Container Apps con Log Analytics, apps internas `kafka` y `redis`, y las dos apps públicas con probes y escalado 1–3 réplicas.

Manifests Kubernetes para AKS (Deployment, Service, probes, HPA, Ingress, ConfigMap) en
[`infra/k8s/base`](infra/k8s/base) con instrucciones en [`infra/k8s/README.md`](infra/k8s/README.md).

## Supuestos

- **RF-06**: no se conoce el canal del equipo médico → alerta persistida + log estructurado (siempre) + webhook
  configurable (Slack/Teams/HTTP) + bandeja con acuse. Detalle en ADR-005.
- **Nivel 5**: la queja administrativa se compara normalizada (sin tildes/mayúsculas) por contención
  (`"Renovación de recetario médico"` cuenta como administrativa).
- **Reporte**: agrupa por hora UTC según `fecha_registro`; la espera se mide hasta la **primera** entrada a consulta
  registrada en la auditoría; horas sin pacientes atendidos devuelven promedio/p95 nulos; rango máximo 31 días.
- **Tiempo en el estado actual** = ahora − instante de la última transición de estado (el escalamiento no es un estado).
- **SLA fijado al registrar** (`sla_minutos` en el paciente): cambiar la configuración afecta a nuevos pacientes, no reescribe la historia.
- **Kafka/Redis en Azure** son Container Apps internas efímeras para la demo; en producción Event Hubs (API Kafka)
  y Azure Cache for Redis, ya soportados por configuración.
- **Corpus**: el mínimo del enunciado, en `asistente-service/src/main/resources/protocolos/corpus.json`; se puede
  ampliar sin tocar código (reindexación automática por checksum) y recalibrar el umbral con `docs/scripts/calibrar_rag.py`.
