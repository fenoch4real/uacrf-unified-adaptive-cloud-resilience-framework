#!/usr/bin/env bash
set -euo pipefail

# UACRF Helper: Configure a Microsoft Azure Subscription for Read-Only Discovery (S03)
# Uses local `az` CLI if installed, otherwise falls back to Dockerized mcr.microsoft.com/azure-cli.
# Usage: ./infra/scripts/setup-azure-sandbox.sh <AZURE_SUBSCRIPTION_ID> [--create-sample-storage]

SUBSCRIPTION_ID="${1:-}"
CREATE_SAMPLE="${2:-}"
SP_NAME="uacrf-discovery-ro"
CREDS_DIR="${HOME}/.config/azure"
CREDS_FILE="${CREDS_DIR}/uacrf-azure-sandbox.json"

if [[ -z "${SUBSCRIPTION_ID}" ]]; then
  echo "Usage: $0 <AZURE_SUBSCRIPTION_ID> [--create-sample-storage]"
  exit 1
fi

run_az() {
  if command -v az >/dev/null 2>&1; then
    az "$@"
  else
    mkdir -p "${HOME}/.azure"
    docker run --rm -it \
      -v "${HOME}/.azure:/root/.azure" \
      mcr.microsoft.com/azure-cli:2.67.0 \
      az "$@"
  fi
}

echo "[UACRF-AZURE] Setting active subscription: ${SUBSCRIPTION_ID}"
run_az account set --subscription "${SUBSCRIPTION_ID}"

echo "[UACRF-AZURE] Registering Resource Graph and Azure Monitor providers..."
run_az provider register --namespace Microsoft.ResourceGraph --wait >/dev/null
run_az provider register --namespace Microsoft.Insights --wait >/dev/null

echo "[UACRF-AZURE] Creating least-privilege read-only Service Principal (${SP_NAME}) with Reader..."
mkdir -p "${CREDS_DIR}"
umask 077
SP_JSON="$(run_az ad sp create-for-rbac \
  --name "${SP_NAME}" \
  --role "Reader" \
  --scopes "/subscriptions/${SUBSCRIPTION_ID}" \
  --output json)"

APP_ID="$(echo "${SP_JSON}" | python3 -c "import sys,json; print(json.load(sys.stdin)['appId'])")"
TENANT_ID="$(echo "${SP_JSON}" | python3 -c "import sys,json; print(json.load(sys.stdin)['tenant'])")"

echo "[UACRF-AZURE] Granting Monitoring Reader role -> ${APP_ID}"
run_az role assignment create \
  --assignee "${APP_ID}" \
  --role "Monitoring Reader" \
  --scope "/subscriptions/${SUBSCRIPTION_ID}" >/dev/null

echo "${SP_JSON}" > "${CREDS_FILE}"
chmod 600 "${CREDS_FILE}"

if [[ "${CREATE_SAMPLE}" == "--create-sample-storage" ]]; then
  RG="uacrf-sandbox-rg"
  SA="uacrfassets$(echo "${SUBSCRIPTION_ID}" | tr -dc 'a-z0-9' | cut -c1-12)"
  echo "[UACRF-AZURE] Ensuring sample resource group ${RG} and storage account ${SA} exist..."
  run_az group create --name "${RG}" --location eastus >/dev/null || true
  run_az storage account create --name "${SA}" --resource-group "${RG}" --location eastus --sku Standard_LRS >/dev/null || true
fi

echo ""
echo "[UACRF-AZURE] Sandbox ready! Saved credentials outside repo at ${CREDS_FILE} (chmod 600)."
echo "  export UACRF_DISCOVERY_AZURE_ENABLED=true"
echo "  export UACRF_DISCOVERY_AZURE_SUB=${SUBSCRIPTION_ID}"
echo "  export UACRF_DISCOVERY_AZURE_TENANT_ID=${TENANT_ID}"
echo "  export UACRF_DISCOVERY_AZURE_CLIENT_ID=${APP_ID}"
echo "  export UACRF_DISCOVERY_AZURE_CREDENTIALS_FILE=${CREDS_FILE}"
