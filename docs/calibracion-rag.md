# Calibración del umbral de similitud del RAG

El umbral `asistente.rag.similitud-minima` decide cuándo una pregunta "no tiene protocolo" sin invocar al modelo
(barrera 1 de RN-05). Se calibró el 2026-11-27 con `text-embedding-3-small` (Azure OpenAI) sobre el corpus actual
(7 fragmentos de 3 protocolos). Valores = similitud coseno con el mejor fragmento.

| Pregunta | Mejor fragmento | Similitud | Esperado |
|---|---|---|---|
| ¿Cuáles son las medidas iniciales ante una crisis hipertensiva? | PROTO-001 · Medidas iniciales | 0.73 | con protocolo |
| ¿Cómo rehidrato a un niño con deshidratación moderada? | PROTO-003 · Rehidratación | 0.73 | con protocolo |
| ¿Cuándo se administra el primer antibiótico en sepsis? | PROTO-002 · Acciones iniciales | 0.68 | con protocolo |
| ¿Qué está contraindicado en una crisis hipertensiva? | PROTO-001 · Contraindicaciones | 0.65 | con protocolo |
| ¿Cuál es la dosis de adrenalina en anafilaxia? | PROTO-001 · Contraindicaciones | 0.45 | **sin** protocolo |
| ¿Cuál es el tratamiento de primera línea para la diabetes tipo 2? | PROTO-001 · Medidas iniciales | 0.38 | **sin** protocolo |
| ¿Cómo se trata una fractura de cadera? | PROTO-001 · Definición | 0.30 | **sin** protocolo |
| Hola, ¿qué tal? | PROTO-001 · Medidas iniciales | 0.22 | **sin** protocolo |

Margen entre clases: 0.45 – 0.65 → umbral elegido **0.50**. Las barreras 2 y 3 (prompt restringido y validación de
citas) cubren los casos límite que superen el umbral sin ser respondibles.

## Cómo recalibrar al ampliar el corpus

```bash
# Requiere AZURE_OPENAI_API_KEY y AZURE_OPENAI_ENDPOINT en el entorno
python docs/scripts/calibrar_rag.py
```

Revisar que ninguna pregunta fuera de dominio supere el umbral y ajustar `ASISTENTE_SIMILITUD_MINIMA` si hace falta.
