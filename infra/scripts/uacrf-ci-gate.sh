#!/usr/bin/env bash
set -euo pipefail

# UACRF Shift-Left CI/CD & GitOps Gate CLI
# Calls EDGE01 POST /v1/policy/ci-gate to block PRs or rollouts introducing P5 shared-fate SPOFs
# or violating fail-closed OPA release rules before production deploy.

EDGE_URL="${UACRF_EDGE_URL:-http://127.0.0.1:8080}"
TENANT_ID="${UACRF_TENANT_ID:-11111111-1111-7111-8111-111111111111}"
ENV_ID="${UACRF_ENV_ID:-22222222-2222-7222-8222-222222222223}"
SERVICE_ID="${UACRF_SERVICE_ID:-urn:uacrf:svc:checkout}"
ENV_KIND="${UACRF_ENV_KIND:-PRODUCTION}"
DEPS_JSON="${UACRF_DEPS_JSON:-[]}"
SHARED_JSON="${UACRF_SHARED_JSON:-[]}"
MULTI_REGION="${UACRF_MULTI_REGION:-true}"
REVERSIBLE="${UACRF_REVERSIBLE:-true}"
BLAST_RADIUS="${UACRF_BLAST_RADIUS:-1}"
RUNBOOK_CERTIFIED="${UACRF_RUNBOOK_CERTIFIED:-true}"
SLO_TARGET="${UACRF_SLO_TARGET:-99.9}"

AUTH_ARGS=()
if [ -n "${UACRF_BEARER_TOKEN:-}" ]; then
  AUTH_ARGS=(-H "Authorization: Bearer ${UACRF_BEARER_TOKEN}")
fi

PAYLOAD=$(cat <<JSON
{
  "tenantId": "${TENANT_ID}",
  "environmentId": "${ENV_ID}",
  "serviceCanonicalId": "${SERVICE_ID}",
  "environmentKind": "${ENV_KIND}",
  "declaredDependencies": ${DEPS_JSON},
  "sharedResources": ${SHARED_JSON},
  "multiRegionRequired": ${MULTI_REGION},
  "reversible": ${REVERSIBLE},
  "blastRadiusCount": ${BLAST_RADIUS},
  "runbookCertified": ${RUNBOOK_CERTIFIED},
  "proposedSloTargetPct": ${SLO_TARGET}
}
JSON
)

RESP=$(curl -sS -w "\n%{http_code}" ${AUTH_ARGS[@]+"${AUTH_ARGS[@]}"} \
  -H "Content-Type: application/json" \
  -H "X-UACRF-Tenant-Id: ${TENANT_ID}" \
  -d "${PAYLOAD}" \
  "${EDGE_URL}/v1/policy/ci-gate")

BODY=$(echo "$RESP" | sed '$d')
HTTP_CODE=$(echo "$RESP" | tail -n1)
echo "UACRF CI Gate HTTP ${HTTP_CODE}: ${BODY}"

if [ "$HTTP_CODE" -lt 200 ] || [ "$HTTP_CODE" -ge 300 ]; then
  echo "FAIL-CLOSED: CI Gate endpoint error"
  exit 1
fi

DECISION=$(python3 -c 'import sys,json; print(json.loads(sys.stdin.read()).get("decision","BLOCK"))' <<< "$BODY")
case "$DECISION" in
  ALLOW) exit 0 ;;
  APPROVAL_REQUIRED)
    echo "NOTICE: Independent two-person approval required before promotion."
    exit 2
    ;;
  *)
    echo "BLOCKED: Shift-left SPOF or OPA policy violation detected."
    exit 1
    ;;
esac
