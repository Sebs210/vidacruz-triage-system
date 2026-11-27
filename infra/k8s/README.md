# Manifests de Kubernetes (AKS)

Manifests listos para AKS (Deployment + Service + probes + HPA + Ingress) gestionados con Kustomize.
El despliegue de referencia de esta entrega se hizo en **Azure Container Apps** (ver `infra/azure/` y ADR-007),
que ejecuta los mismos contenedores sin administrar nodos; estos manifests son el camino equivalente para AKS.

## Requisitos previos

- Un clúster AKS con el add-on de *application routing* (`az aks approuting enable`) o ingress-nginx.
- Infraestructura compartida: Azure Database for PostgreSQL Flexible Server (extensión `VECTOR` habilitada),
  Kafka (Azure Event Hubs con API Kafka o un broker en el clúster) y Redis (Azure Cache o en el clúster).
- Imágenes publicadas en un ACR vinculado al clúster (`az aks update --attach-acr`).

## Despliegue

```bash
# 1. Ajustar ACR, hosts y endpoints
sed -i 's/<ACR>/miacr/g' infra/k8s/base/kustomization.yaml
#    y editar infra/k8s/base/configmap.yaml (DB_HOST, KAFKA_BOOTSTRAP_SERVERS, REDIS_HOST, AZURE_OPENAI_ENDPOINT)

# 2. Secrets (nunca versionados)
kubectl create namespace vidacruz
kubectl -n vidacruz create secret generic vidacruz-secrets \
  --from-literal=TRIAGE_DB_USER=triage --from-literal=TRIAGE_DB_PASSWORD='...' \
  --from-literal=ASISTENTE_DB_USER=asistente --from-literal=ASISTENTE_DB_PASSWORD='...' \
  --from-literal=TRIAGE_API_KEYS='recepcion:...' --from-literal=ASISTENTE_API_KEYS='medico:...' \
  --from-literal=AZURE_OPENAI_API_KEY='...'

# 3. Aplicar
kubectl apply -k infra/k8s/base
kubectl -n vidacruz rollout status deploy/triage-service deploy/asistente-service
```

Para producción, los secrets deberían venir de Azure Key Vault mediante el *Secrets Store CSI Driver*
(`SecretProviderClass`) y la identidad de carga de trabajo (workload identity) del clúster.

## Validación local sin clúster

```bash
kubectl kustomize infra/k8s/base
```
