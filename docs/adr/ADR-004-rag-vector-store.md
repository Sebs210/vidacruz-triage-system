# ADR-004 — RAG con Spring AI + Azure OpenAI, vector store pgvector accedido por R2DBC

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

El asistente debe responder solo con contenido del corpus oficial, citando fuentes, y entrar en modo degradado si el
proveedor de IA falla. El stack es WebFlux: ninguna llamada bloqueante puede ejecutarse en el event loop.
Spring AI y LangChain4j eran las opciones de framework; el vector store es libre.

## Decisión

### Framework y proveedor
- **Spring AI 1.1** con `spring-ai-starter-model-azure-openai`. Se integra con la autoconfiguración de Boot y expone
  `ChatModel`/`EmbeddingModel` que se envuelven tras puertos propios (`GeneradorRespuestas`, `ProveedorEmbeddings`)
  para mockearlos en tests.
- **Azure OpenAI** (`gpt-4.1-mini` para chat, `text-embedding-3-small` para embeddings, 1536 dims) en la misma
  suscripción del despliegue: credenciales por variable de entorno/secret, sin salir de Azure.
- **Chat por streaming**: `ChatModel.stream()` usa el cliente *async* del SDK de Azure (Reactor Netty), por lo que
  la generación es no bloqueante de extremo a extremo. **Embeddings**: el cliente es síncrono, se despacha a
  `Schedulers.boundedElastic()`; nunca toca el event loop.

### Vector store
- **pgvector en la misma instancia PostgreSQL** del sistema, con una tabla propia del asistente
  (`fragmento_protocolo`, columna `vector(1536)`, índice HNSW coseno).
- **Acceso por R2DBC propio** en lugar de `PgVectorStore` de Spring AI: ese store usa `JdbcTemplate` (bloqueante).
  Con R2DBC la búsqueda `1 - (embedding <=> consulta)` se ejecuta en la base y el resultado llega como `Flux`.
- **Indexación idempotente**: al arrancar se compara el SHA-256 del `corpus.json` con `corpus_version`; solo se
  reembebe si cambió. El indicador de salud `corpus` forma parte de *readiness*: el pod no recibe tráfico hasta
  tener el corpus indexado.

### Anti-alucinación (RN-05) en tres barreras
1. **Umbral de similitud** (`asistente.rag.similitud-minima`, por defecto 0.50): sin fragmentos relevantes se
   responde el aviso "no existe protocolo disponible" **sin invocar al modelo**. Calibrado con embeddings reales:
   preguntas con protocolo ≥ 0.65 (crisis hipertensiva 0.73, sepsis 0.68, deshidratación 0.73); sin protocolo
   ≤ 0.45 (diabetes 0.38, anafilaxia 0.45, fractura 0.30, saludo 0.22).
2. **Prompt restringido** con salida JSON (`encontrado`, `respuesta`, `fuentes`), temperatura 0.
3. **Validación de citas**: cada fuente citada debe coincidir (protocolo + sección) con un fragmento realmente
   recuperado; las inválidas se descartan y, si no queda ninguna válida, la respuesta completa se rechaza y se
   devuelve el aviso. El tipo `RespuestaAsistente.CON_PROTOCOLO` no puede construirse sin fuentes.

### Modo degradado
- Circuit breaker Resilience4j `llm` (ventana 10, mínimo 4 llamadas, 50 % fallos, 30 s abierto, llamadas lentas
  > 15 s cuentan como fallo) + timeouts (chat 20 s, embeddings 10 s). Cualquier fallo se traduce a
  `LlmNoDisponibleException` → **HTTP 503** con `modoDegradado: true`, `circuitoAbierto` y `Retry-After`.
- El endpoint de estado de urgencias no depende del LLM y sigue funcionando con el circuito abierto.

## Alternativas consideradas

- *LangChain4j*: equivalente; Spring AI encaja mejor con Boot 3.5 (autoconfiguración, observabilidad Micrometer).
- *Vector store in-memory (`SimpleVectorStore`)*: cero infraestructura, pero cada réplica reembebe al arrancar y no
  sobrevive reinicios; pgvector reutiliza el PostgreSQL ya existente.
- *Redis como vector store*: posible (RediSearch), pero el Redis del sistema es una caché de vista; mezclar roles
  complica la operación.
- *Pedir al modelo que juzgue relevancia sin umbral*: cada pregunta fuera de dominio costaría una llamada al LLM y
  dependería de su criterio; el umbral elimina la llamada y es determinista.

## Consecuencias

- Respuestas reproducibles y auditables (fuentes verificadas en código, no solo en el prompt) (+).
- El umbral es un parámetro operativo: ampliar el corpus exige recalibrarlo (script en `docs/calibracion-rag.md`) (±).
- Dependencia de un único proveedor de IA; cambiar de proveedor es cambiar el starter y dos adaptadores (±).
