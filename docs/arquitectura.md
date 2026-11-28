# Arquitectura

## Vista de contexto y contenedores

```mermaid
flowchart LR
    subgraph Clientes
        R[Recepción / estaciones médicas]
        M[Equipo médico]
        T[Tablero / integraciones]
    end

    subgraph triage["triage-service (WebFlux, :8081)"]
        TA[API REST\nX-API-Key]
        TC[Clasificador RN-01\nMáquina de estados RF-02]
        TS[Monitor SLA\nFlux.interval]
        TO[Outbox relay\nreactor-kafka]
        TAL[Alertas RF-06\nlog + webhook + bandeja]
    end

    subgraph asistente["asistente-service (WebFlux, :8082)"]
        AA[API REST\nX-API-Key]
        RAG[RAG 3 barreras\nSpring AI]
        CB[Circuit breaker\nResilience4j]
        KC[Consumidor\nreactor-kafka]
    end

    PG[(PostgreSQL 16\ntriage · asistente+pgvector)]
    K[[Kafka\ntriaje.eventos]]
    RD[(Redis\nurgencias:activos)]
    AOAI[Azure OpenAI\ngpt-4.1-mini · text-embedding-3-small]
    WH[Webhook\nSlack/Teams]

    R -->|POST /triage/pacientes\nPATCH estado| TA
    M -->|GET /triage/alertas/pendientes\nPOST atender| TA
    M -->|POST /asistente/consulta| AA
    T -->|GET /asistente/estado-urgencias\nGET /triage/reportes/operacion| AA
    T --> TA

    TA --> TC --> PG
    TS --> PG
    TC -->|outbox tx| PG
    TO -->|FOR UPDATE SKIP LOCKED| PG
    TO --> K
    TS --> TAL --> WH
    K --> KC --> RD
    AA --> RAG --> CB --> AOAI
    RAG -->|similitud coseno| PG
    AA --> RD
```

## Flujo de un paciente

```mermaid
sequenceDiagram
    autonumber
    participant Rec as Recepción
    participant TS as triage-service
    participant DB as PostgreSQL
    participant K as Kafka
    participant AS as asistente-service
    participant RD as Redis
    participant Med as Equipo médico

    Rec->>TS: POST /triage/pacientes (signos vitales)
    TS->>TS: validar rangos · clasificar RN-01 · SLA RN-02
    TS->>DB: tx: paciente + auditoría + outbox(paciente_registrado)
    TS-->>Rec: 201 {id, nivel, slaMinutos, estado, fechaRegistro}
    TS->>K: relé outbox → paciente_registrado (clave = pacienteId)
    K->>AS: consumidor (backpressure)
    AS->>RD: HSET urgencias:activos id nivel

    loop cada intervalo configurable
        TS->>DB: UPDATE … SET escalado=true WHERE estado='REGISTRADO' AND escalado=false AND SLA vencido
        alt 1 fila afectada (primera vez)
            TS->>DB: auditoría + outbox(paciente_escalado) + alerta
            TS->>Med: log estructurado + webhook (best-effort)
            TS->>K: paciente_escalado
        else 0 filas (ya escalado / en consulta / alta)
            TS->>TS: no-op (RN-03)
        end
    end

    Med->>TS: PATCH estado EN_CONSULTA
    TS->>DB: tx: estado + auditoría + outbox(paciente_en_consulta)
    TS->>K: paciente_en_consulta
    Med->>TS: POST /triage/alertas/{id}/atender
    Med->>TS: PATCH estado ALTA
    TS->>K: paciente_alta
    K->>AS: paciente_alta
    AS->>RD: HDEL urgencias:activos id
```

## Consulta al asistente (RAG con anti-alucinación)

```mermaid
flowchart TD
    Q[Pregunta] --> V{¿5–500 caracteres?}
    V -- no --> E400[400]
    V -- sí --> EMB[Embedding de la pregunta\nAzure OpenAI · boundedElastic]
    EMB --> S[pgvector: top-4 con similitud ≥ 0.50]
    S --> H{¿hay fragmentos?}
    H -- no --> SIN["200 SIN_PROTOCOLO\n(sin llamar al LLM)"]
    H -- sí --> LLM[Chat streaming con contexto\nJSON {encontrado, respuesta, fuentes}]
    LLM -- error / timeout / circuito abierto --> E503[503 modoDegradado]
    LLM --> VAL{¿encontrado y\ncitas ⊆ fragmentos recuperados?}
    VAL -- no --> SIN
    VAL -- sí --> OK["200 CON_PROTOCOLO + fuentes verificadas"]
```

## Estructura interna (hexagonal)

```
<servicio>/src/main/java/com/vidacruz/<servicio>/
├── domain/            modelo, reglas y excepciones de negocio (sin Spring)
│   ├── model/
│   ├── service/       p. ej. ClasificadorTriaje (RN-01)
│   └── exception/
├── application/
│   ├── port/in/       casos de uso (interfaces)
│   ├── port/out/      repositorios, publicador, notificador, LLM, métricas
│   └── service/       orquestación transaccional de los casos de uso
└── infrastructure/
    ├── web/           controladores, DTOs validados, ProblemDetail
    ├── persistence/   R2DBC (+ SQL avanzado del reporte, pgvector)
    ├── messaging/     outbox + KafkaSender / KafkaReceiver
    ├── scheduler/     monitor de SLA reactivo
    ├── alertas/       canales RF-06
    ├── ia/            adaptadores Spring AI + circuit breaker
    ├── redis/         vista de urgencias
    ├── seguridad/     API key (Spring Security WebFlux)
    ├── observabilidad/ correlación, métricas, health
    └── config/        propiedades tipadas, Clock
```

## Decisiones de diseño reactivo

| Preocupación | Cómo se resuelve |
|---|---|
| Sin bloqueos en el event loop | R2DBC para toda la persistencia; `reactor-kafka` para producir/consumir; `WebClient` para el webhook; `ChatModel.stream()` (SDK async) para el LLM; el único cliente síncrono (embeddings) se despacha a `boundedElastic`. Flyway corre una vez al arrancar, antes de servir tráfico. |
| Transacciones | `@Transactional` reactivo y `TransactionalOperator` sobre `R2dbcTransactionManager`; outbox dentro de la misma transacción. |
| Backpressure | `KafkaReceiver.receive()` solo pide registros al ritmo del `concatMap`; el relé del outbox trabaja por lotes acotados; `Flux.interval` con `onBackpressureDrop` + `concatMap(…, 1)` evita solapamiento de pasadas. |
| Concurrencia entre réplicas | `UPDATE … WHERE escalado=false` (idempotencia RN-03) y `FOR UPDATE SKIP LOCKED` en el outbox. |
| Propagación de contexto | `Hooks.enableAutomaticContextPropagation()` + `ThreadLocalAccessor` para `correlationId`; Micrometer Tracing añade `traceId`/`spanId` a cada línea de log. |
