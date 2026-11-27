# VidaCruz – Sistema de triaje digital con asistente clínico

> Prueba técnica Dev. WebFlux (Senior / Arquitecto). Backend reactivo en Java 21 + Spring Boot 3.

Trabajo en progreso. Este README se completa a medida que avanza la implementación:
arquitectura, instrucciones de ejecución, decisiones (ADR) y URL de despliegue en Azure.

## Módulos

| Módulo | Responsabilidad |
|---|---|
| `triage-service` | Registro y clasificación de pacientes (RN-01), flujo de estados, monitoreo de SLA y escalamiento, auditoría clínica, reporte de operación, alertas al equipo médico |
| `asistente-service` | Asistente clínico con RAG sobre protocolos (anti-alucinación, citas obligatorias) y vista en tiempo real de la urgencia reconstruida desde Kafka |

## Estado

- [x] Dominio del triaje: clasificación RN-01 (E1–E6), máquina de estados, SLA, idempotencia de escalamiento
- [ ] Persistencia R2DBC + auditoría inmutable
- [ ] API REST + validaciones + seguridad
- [ ] Kafka (outbox) + monitor de SLA + alertas
- [ ] Reporte de operación (SQL avanzado)
- [ ] Asistente: RAG, circuit breaker, estado de urgencias
- [ ] docker-compose, Kubernetes, despliegue en Azure
- [ ] ADR y documentación final
