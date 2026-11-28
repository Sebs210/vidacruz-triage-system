# ADR-007 — Despliegue en Azure Container Apps (con manifests AKS equivalentes)

**Estado:** aceptada · **Fecha:** 2026-11-27

## Contexto

El enunciado pide manifests de Kubernetes (Deployment, Service, probes) con Azure como objetivo, a elegir entre
AKS y Azure Container Apps (ACA), y una URL pública desplegada. La suscripción disponible es de prueba gratuita
(límite de gasto, cuota de vCPU reducida) y el plazo es de tres días.

## Decisión

- **Azure Container Apps (plan Consumption)** como despliegue de referencia:
  - Ejecuta las mismas imágenes OCI que AKS, con probes de startup/readiness/liveness, escalado a cero/HTTP
    concurrency, HTTPS gestionado y Log Analytics integrado.
  - Sin nodos que administrar ni cuota de VMs: compatible con la suscripción gratuita.
  - Despliegue reproducible con `infra/azure/deploy.sh` (idempotente) y plantillas YAML de Container App por servicio.
- **Manifests Kubernetes completos** en `infra/k8s/base` (Kustomize): Deployments con probes, recursos y
  `securityContext`, Services, Ingress (application routing de AKS), HPA y ConfigMap. Validados con
  `kubectl kustomize`; documentado cómo aplicarlos en AKS.
- **Datos gestionados**: Azure Database for PostgreSQL Flexible Server (B1ms, versión 16, extensión `VECTOR`
  habilitada, SSL obligatorio) con dos bases (`triage`, `asistente`).
- **Kafka y Redis como Container Apps internas** (ingress TCP, sin exposición pública) para la demo. Son
  efímeras (sin volumen persistente): aceptable porque el triaje usa outbox (los eventos se reconstruyen) y la
  vista de Redis es una proyección reconstruible desde Kafka. En producción se sustituirían por **Azure Event Hubs
  (API Kafka)** y **Azure Cache for Redis** cambiando solo variables de entorno (`KAFKA_SECURITY_PROTOCOL`,
  `KAFKA_SASL_*`, `REDIS_SSL`), ya previstas en la configuración.
- **Imágenes** construidas en la nube con `az acr build` (no requiere Docker local ni push de credenciales).

## Alternativas consideradas

- *AKS*: más control (network policies, operadores, service mesh), pero un clúster mínimo consume la cuota de vCPU de
  la suscripción de prueba y añade horas de operación sin aportar a la evaluación funcional. Los manifests quedan
  listos para cuando exista un clúster.
- *Azure Event Hubs desde el inicio*: coste fijo mensual y configuración SASL; se dejó preparado pero no activado.

## Consecuencias

- URL pública HTTPS en minutos, costos ~0 en reposo (+).
- Kafka/Redis de demo no son de producción: pérdida de offsets al reiniciar el broker (los consumidores releen
  desde `earliest`, y la vista es idempotente) (±).
