#!/usr/bin/env bash
# =====================================================================================
# Despliegue idempotente de VidaCruz en Azure Container Apps (ADR-007).
#
#   infra/azure/deploy.sh            # crea/actualiza todo y publica imágenes con el commit actual como tag
#   TAG=v1 infra/azure/deploy.sh     # tag de imagen explícito
#
# Requisitos: az CLI con sesión iniciada (az login), Docker y la extensión containerapp (se instala sola).
# Recursos (todos en $RG):
#   - ACR: imágenes construidas con Docker local y publicadas con push
#     (ACR Tasks / `az acr build` no está disponible en suscripciones de prueba)
#   - Azure Database for PostgreSQL Flexible Server B1ms con extensión VECTOR y dos bases (triage, asistente)
#   - Azure OpenAI (ya existente: vidacruz-openai) → se lee la key, nunca se escribe en disco
#   - Entorno de Container Apps + Log Analytics
#   - kafka y redis como container apps internas (ingress TCP); triage-service y asistente-service externas (HTTPS)
# Las credenciales se generan aquí y se guardan únicamente como secrets de Container Apps.
# =====================================================================================
set -euo pipefail

RG="${RG:-rg-vidacruz}"
LOC="${LOC:-eastus}"
# PostgreSQL Flexible Server está restringido en varias regiones para suscripciones de prueba:
# se intenta en orden hasta que una lo permita (PG_LOC fuerza una región concreta).
PG_LOCS="${PG_LOC:-centralus westus3 eastus2 southcentralus westus2 northcentralus canadacentral northeurope westeurope brazilsouth}"
PG_SKUS="${PG_SKU:-Standard_B1ms Standard_B2s Standard_B2ms}"
OPENAI_NAME="${OPENAI_NAME:-vidacruz-openai}"
TAG="${TAG:-$(git rev-parse --short HEAD 2>/dev/null || date +%Y%m%d%H%M)}"

SUB_ID=$(az account show --query id -o tsv)
SUFIJO=$(echo "$SUB_ID" | tr -d '-' | cut -c1-6)
ACR="vidacruzacr${SUFIJO}"
PG="${PG_NAME:-vidacruz-pg-${SUFIJO}}"
ENV_NAME="vidacruz-env"
PG_ADMIN="vidacruz"

cd "$(dirname "$0")/../.."
log() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }

az config set extension.use_dynamic_install=yes_without_prompt core.only_show_errors=true >/dev/null 2>&1 || true
az extension add --name containerapp --upgrade >/dev/null 2>&1 || true

# ---------------------------------------------------------------- credenciales (idempotentes)
# Se reutilizan las que ya existan como secrets; si no, se generan.
secreto_existente() { az containerapp secret show -n "$1" -g "$RG" --secret-name "$2" --query value -o tsv 2>/dev/null || true; }
aleatorio() { openssl rand -hex 24; }

PG_PASS=${PG_PASSWORD:-$(secreto_existente triage-service db-password)}; PG_PASS=${PG_PASS:-$(aleatorio)}
TRIAGE_KEY=$(secreto_existente triage-service api-keys); TRIAGE_KEY=${TRIAGE_KEY:-recepcion:$(aleatorio)}
ASISTENTE_KEY=$(secreto_existente asistente-service api-keys); ASISTENTE_KEY=${ASISTENTE_KEY:-medico:$(aleatorio)}

# ---------------------------------------------------------------- grupo y registro
log "Grupo de recursos $RG ($LOC)"
az group create -n "$RG" -l "$LOC" -o none

log "Azure Container Registry $ACR"
az acr show -n "$ACR" -g "$RG" -o none 2>/dev/null || az acr create -n "$ACR" -g "$RG" --sku Basic --admin-enabled true -o none
ACR_SERVER=$(az acr show -n "$ACR" -g "$RG" --query loginServer -o tsv)
ACR_USER=$(az acr credential show -n "$ACR" -g "$RG" --query username -o tsv)
ACR_PASS=$(az acr credential show -n "$ACR" -g "$RG" --query 'passwords[0].value' -o tsv)

log "Construyendo imágenes localmente y publicándolas en $ACR_SERVER (tag $TAG)"
# Reintentos: la resolución DNS (Docker Hub, ACR) puede fallar de forma transitoria
reintentar() { local i; for i in 1 2 3 4 5; do "$@" && return 0; echo "  fallo en '$1' (intento $i), reintentando en 15s" >&2; sleep 15; done; return 1; }
reintentar az acr login -n "$ACR" -o none
construir() {
  local svc=$1 intento
  for intento in 1 2 3 4 5; do
    docker build -q -f "$svc/Dockerfile" -t "$ACR_SERVER/vidacruz/$svc:$TAG" -t "$ACR_SERVER/vidacruz/$svc:latest" . >/dev/null && return 0
    echo "  build de $svc falló (intento $intento), reintentando en 15s" >&2; sleep 15
  done
  return 1
}
construir triage-service
construir asistente-service
( reintentar docker push -q "$ACR_SERVER/vidacruz/triage-service:$TAG" >/dev/null && reintentar docker push -q "$ACR_SERVER/vidacruz/triage-service:latest" >/dev/null ) &
PID_T=$!
( reintentar docker push -q "$ACR_SERVER/vidacruz/asistente-service:$TAG" >/dev/null && reintentar docker push -q "$ACR_SERVER/vidacruz/asistente-service:latest" >/dev/null ) &
PID_A=$!

# ---------------------------------------------------------------- PostgreSQL (en paralelo con los push)
log "PostgreSQL Flexible Server $PG"
# Un intento anterior puede haber dejado el servidor en estado Dropping: esperar a que desaparezca
while [ "$(az postgres flexible-server show -n "$PG" -g "$RG" --query state -o tsv 2>/dev/null)" = "Dropping" ]; do
  echo "  servidor anterior en estado Dropping, esperando..." >&2; sleep 15
done
if ! az postgres flexible-server show -n "$PG" -g "$RG" -o none 2>/dev/null; then
  creado=""
  for loc in $PG_LOCS; do
    for sku in $PG_SKUS; do
      log "  intentando región $loc con SKU $sku"
      if az postgres flexible-server create -n "$PG" -g "$RG" -l "$loc"            --tier Burstable --sku-name "$sku" --storage-size 32 --version 16            --admin-user "$PG_ADMIN" --admin-password "$PG_PASS"            --public-access 0.0.0.0 --yes -o none; then
        creado="$loc/$sku"; break 2
      fi
      # Un intento fallido puede dejar el servidor en estado Dropping (nombre reservado): esperar a que desaparezca
      while az postgres flexible-server show -n "$PG" -g "$RG" -o none 2>/dev/null; do sleep 15; done
    done
  done
  [ -n "$creado" ] || { echo "No fue posible crear PostgreSQL Flexible Server (regiones: $PG_LOCS; SKUs: $PG_SKUS)" >&2; exit 1; }
  log "  PostgreSQL creado en $creado"
fi
az postgres flexible-server parameter set -g "$RG" -s "$PG" -n azure.extensions -v VECTOR -o none
for db in triage asistente; do
  az postgres flexible-server db show -g "$RG" -s "$PG" -d "$db" -o none 2>/dev/null \
    || az postgres flexible-server db create -g "$RG" -s "$PG" -d "$db" -o none
done
PG_HOST=$(az postgres flexible-server show -n "$PG" -g "$RG" --query fullyQualifiedDomainName -o tsv)

# ---------------------------------------------------------------- Azure OpenAI
log "Azure OpenAI $OPENAI_NAME"
OPENAI_ENDPOINT=$(az cognitiveservices account show -n "$OPENAI_NAME" -g "$RG" --query properties.endpoint -o tsv)
OPENAI_KEY=$(az cognitiveservices account keys list -n "$OPENAI_NAME" -g "$RG" --query key1 -o tsv)

# ---------------------------------------------------------------- entorno de Container Apps
log "Entorno de Container Apps $ENV_NAME"
az containerapp env show -n "$ENV_NAME" -g "$RG" -o none 2>/dev/null \
  || az containerapp env create -n "$ENV_NAME" -g "$RG" -l "$LOC" -o none
ENV_ID=$(az containerapp env show -n "$ENV_NAME" -g "$RG" --query id -o tsv)

# ---------------------------------------------------------------- Kafka y Redis internos
log "Kafka (KRaft, un nodo, ingress TCP interno)"
az containerapp show -n kafka -g "$RG" -o none 2>/dev/null || az containerapp create -n kafka -g "$RG" --environment "$ENV_NAME" \
  --image apache/kafka:3.9.1 --ingress internal --transport tcp --target-port 9092 --exposed-port 9092 \
  --min-replicas 1 --max-replicas 1 --cpu 1.0 --memory 2.0Gi -o none \
  --env-vars KAFKA_NODE_ID=1 KAFKA_PROCESS_ROLES=broker,controller "KAFKA_CONTROLLER_QUORUM_VOTERS=1@localhost:9093" \
    "KAFKA_LISTENERS=PLAINTEXT://:9092,CONTROLLER://:9093" "KAFKA_ADVERTISED_LISTENERS=PLAINTEXT://kafka:9092" \
    "KAFKA_LISTENER_SECURITY_PROTOCOL_MAP=PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT" KAFKA_CONTROLLER_LISTENER_NAMES=CONTROLLER \
    KAFKA_INTER_BROKER_LISTENER_NAME=PLAINTEXT KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR=1 \
    KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR=1 KAFKA_TRANSACTION_STATE_LOG_MIN_ISR=1 \
    KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS=0 KAFKA_AUTO_CREATE_TOPICS_ENABLE=false CLUSTER_ID=vidacruz-kraft-cluster-0001

log "Redis (ingress TCP interno)"
az containerapp show -n redis -g "$RG" -o none 2>/dev/null || az containerapp create -n redis -g "$RG" --environment "$ENV_NAME" \
  --image redis:7-alpine --ingress internal --transport tcp --target-port 6379 --exposed-port 6379 \
  --min-replicas 1 --max-replicas 1 --cpu 0.25 --memory 0.5Gi -o none \

log "Esperando push de imágenes"
wait $PID_T; wait $PID_A

# ---------------------------------------------------------------- servicios
desplegar_app() {
  local nombre=$1 plantilla=$2
  log "Container App $nombre"
  # Sustitución de ${VAR} en bash puro (envsubst en Git Bash convierte valores que parecen rutas, p. ej. /subscriptions/...)
  local NOMBRE="$nombre" contenido v
  contenido=$(<"$plantilla")
  for v in NOMBRE ENV_ID ACR_SERVER ACR_USER ACR_PASS TAG PG_HOST PG_ADMIN PG_PASS TRIAGE_KEY ASISTENTE_KEY OPENAI_ENDPOINT OPENAI_KEY; do
    contenido=${contenido//"\${$v}"/${!v}}
  done
  local yaml; yaml=$(mktemp)
  printf '%s
' "$contenido" > "$yaml"
  if az containerapp show -n "$nombre" -g "$RG" -o none 2>/dev/null; then
    az containerapp update -n "$nombre" -g "$RG" --yaml "$yaml" -o none
  else
    az containerapp create -n "$nombre" -g "$RG" --yaml "$yaml" -o none
  fi
  rm -f "$yaml"
}
desplegar_app triage-service infra/azure/triage-service.yaml
desplegar_app asistente-service infra/azure/asistente-service.yaml

TRIAGE_URL="https://$(az containerapp show -n triage-service -g "$RG" --query properties.configuration.ingress.fqdn -o tsv)"
ASISTENTE_URL="https://$(az containerapp show -n asistente-service -g "$RG" --query properties.configuration.ingress.fqdn -o tsv)"

cat <<EOF

================================================================================
 Despliegue completado (tag $TAG)
   triage-service     $TRIAGE_URL
   asistente-service  $ASISTENTE_URL
   health             $TRIAGE_URL/actuator/health/readiness
                      $ASISTENTE_URL/actuator/health/readiness

 API keys (header X-API-Key) — guardadas como secrets de Container Apps:
   triage:    ${TRIAGE_KEY#*:}
   asistente: ${ASISTENTE_KEY#*:}
================================================================================
EOF
