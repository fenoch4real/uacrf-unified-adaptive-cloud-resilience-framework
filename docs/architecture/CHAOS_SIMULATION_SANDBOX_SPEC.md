# UACRF Chaos & Multi-Cloud Simulation Sandbox Design Specification (`infra/chaos/`)

> **Purpose:** Provide a reproducible, strictly nonproduction/staging **Chaos Toolkit (`chaostoolkit`) + Toxiproxy** simulation workbench proving **every core UACRF capability (`S01`–`S14`, `OPA`, `Keycloak OIDC`, `ml-trainer`, `P1`–`P7`)** across DNS, network, container/infrastructure, and cloud-connectivity faults—plus **five reference cloud case studies** (**Northstar Checkout**, **AWS**, **Google Cloud**, **Microsoft Azure**, and **Oracle Cloud Infrastructure**) alongside live non-production connected services.

---

## 1. Architecture Blueprint

![UACRF Chaos Simulation Sandbox & 4 Multi-Cloud Case Studies](../assets/uacrf-chaos-sandbox-blueprint.svg)

---

## 2. Three Execution Modes (Standalone Simulator, Interactive Workbench, Live UACRF Target)

To make every case study runnable immediately on a single laptop **and** usable against live UACRF containers or upstream cloud clusters:

1. **Mode 1 — Standalone Multi-Topology Simulator + Toxiproxy (`run_sandbox.py` & `standalone` state):**
   - A compact Python/FastAPI target cluster in `infra/chaos/uacrf_chaos/target_server.py` (with profiles in `profiles.py` and light-theme UI in `dashboard.py`) boots the selected case study's exact service graph (`northstar`, `aws-retail`, `gcp-boutique`, `azure-store`, `oci-cloud`), routes inter-service/DB/queue calls through **Toxiproxy**, exposes synthetic `/checkout` and `/health` probes, and enforces UACRF's exact `P1`–`P7` safety checks.
   - Runs automatically via an embedded FastAPI server in `run_sandbox.py --case-study all`, or via `docker compose -f infra/chaos/docker-compose.chaos.yml up -d` and `--sandbox-url http://127.0.0.1:8490`.

2. **Mode 2 — Interactive Chaos Workbench UI (`GET /` on `:8490` & Live UACRF Push):**
   - Served directly at `http://127.0.0.1:8490/` (and opened via query-bound external links `?mode=live&tenantId=...&environmentId=...` from non-production UACRF `/setup` and `/experiments`) and locked strictly to **`Nonproduction / Staging Only`** (`environmentKind="nonproduction"`, rejecting `production` targeting with `HTTP 400`).
   - All sample apps (`northstar`, `aws-retail`, `gcp-boutique`, `azure-store`, `oci-cloud`), Terraform Multi-Cloud Lab presets (`tf-lab-all` 19-node mesh with normalized per-cloud AI agents, `tf-lab-aws`, `tf-lab-gcp`, `tf-lab-azure`, `tf-lab-oci`), the **Custom Terraform & Shared-Fate SPOF Builder** (`POST /admin/custom-terraform`), **Push Config → UACRF** (`POST /admin/provision-uacrf`), **Purge UACRF Workspace** (`POST /admin/purge-uacrf`), instant fault drills, latency/AI-drift sliders, and red-team security probes live exclusively here in Chaos Sandbox (`:8490`) so UACRF (`:8080`) remains clean and free of demo/testing fixtures. *(The public marketing preview in `uacrf-website`'s `/guide` `ChaosSandboxSimulator` runs strictly as an offline browser simulation without live Docker `edge-gateway` wiring.)*
   - In **Live UACRF Instance** mode, selecting any sample app, Terraform lab preset, or custom Terraform/SPOF config automatically flushes and provisions read-only connectors, catalog services/AI workloads (`/v1/agent-workloads`), normalized AI dependency proofs (`/v1/evidence/ai-dependencies`), `SHADOW` ML Model Cards (`/v1/models`), customer journeys with two-person-approved Business Impact Profiles, canonical Neo4j edges (`Neo4jOntology` including `USES_MODEL`), S05 evaluations, P4 assessments, and P5 failover path certifications in live UACRF (`:8080`), while `/admin/workbench-state` and `/admin/security-probe` drive live evaluations, proposals, and advisory runs visible natively in the UACRF Operator Portal (`:8080/`, `/dependencies`, `/agents`, `/ai-dependencies`, `/models`, `/control`, `/assess`, `/control/approvals`, `/advisory`).

3. **Mode 3 — Upstream Reference Cluster Overlay (`--sandbox-url` / `UACRF_CHAOS_SANDBOX_URL`):**
   - Optional overlays under `infra/chaos/case-studies/<cloud>/` for targeting deployed upstream instances of:
     - **AWS Retail Store Sample App** (`aws-containers/retail-store-sample-app`)
     - **Google Cloud Online Boutique** (`GoogleCloudPlatform/microservices-demo`)
     - **Azure AKS Store Demo** (`Azure-Samples/aks-store-demo`)
   - Maps Chaos Toolkit HTTP/Toxiproxy actions against live pods/namespaces while UACRF evaluates the exact same `P1`–`P7` safety gates (`S10` zero-assumption OPA, `P2` graph delta, `P6` probe rollback).

---

## 3. Five Supported Reference Case Studies (+ Live Discovered Targets)

| Case Study | Reference Architecture | Simulated Stack & Dependencies | Highlighted UACRF Proof Points |
|---|---|---|---|
| **0. Northstar Checkout *(Default)*** | UACRF Canonical Reference (`rev23`) | `checkout-svc`, `payment-api`, shared `idp-auth`, `kms-key`, `dns-primary` | Full `F01`–`F14` safety baseline (`UNKNOWN` on blackout / connector auth failure, zero-assumption `OPA` gate, Keycloak JWT tamper block, `P2`/`P3`/`P5`/`P6`/`P7`) |
| **1. AWS Retail Store** | `aws-containers/retail-store-sample-app` | `ui` → `checkout` → `orders` (`RDS Postgres`) + `carts` (`DynamoDB`) + `rabbitmq` + `catalog` (`MySQL`) | `RDS`/connection pool saturation via Toxiproxy, `RabbitMQ` DLQ backlog (`PLT-QUE-001`), `P5` shared KMS/AZ coupling detection across failover path, `S11` rollback + `P6` checkout journey probe |
| **2. GCP Online Boutique** | `GoogleCloudPlatform/microservices-demo` | `frontend` → `checkoutservice` → `cartservice` (`Redis`) + `paymentservice` + `currencyservice` + `recommendationservice` (`AI`) | `Redis` cart latency spike, `AI` recommendation subgroup drift (`S04` 6-aspect check + `S08` Model Card drift auto-demotion), `P7` Critic dissent when AI advisor downplays risk |
| **3. Azure AKS Store Demo** | `Azure-Samples/aks-store-demo` | `store-front` → `order-service` → `azure-service-bus` → `makeline-service` (`Cosmos DB`) + `product-service` (`Azure OpenAI`) | `Cosmos DB` 429 RU throttling, `Service Bus` queue stall, PII scrubbing on order telemetry (`S03`), mid-approval graph fan-out triggering `P2` `409 MATERIAL_GRAPH_DELTA_INVALIDATED`, `S12` `Learn -> Adapt` proposal closure |
| **4. OCI Enterprise Cloud Native** | `oracle-samples/oci-cloud-native-sandbox` | `oke-api-gateway`, `oci-orders-svc`, `oci-payment-adapter`, `oci-vault-kms`, `adb-autonomous-tx`, `oci-streaming-oss` | OCI Vault KMS & `us-sanjose-1` region shared-fate checks (`P5`), multi-cloud blindspot (`PROVISIONAL` connector sync), and OKE failover path validation |

---

## 4. Implemented Directory Layout & Artifacts (`infra/chaos/`)

```text
infra/chaos/
├── README.md                              # Quickstart for interactive workbench, Chaos Toolkit CLI & Docker
├── Dockerfile                             # Containerized workbench (:8490) wired into root --profile uacrf
├── requirements.txt                       # chaostoolkit, httpx, fastapi, uvicorn, pydantic, pytest
├── docker-compose.chaos.yml               # Toxiproxy + UACRF Target Simulator + optional upstream profiles
├── uacrf_chaos/
│   ├── __init__.py
│   ├── dashboard.py                       # Light-theme interactive Chaos Sandbox UI (Samples, Terraform Presets, Custom SPOF Builder, Faults)
│   ├── profiles.py                        # Case Studies (Northstar/AWS/GCP/Azure/OCI), TERRAFORM_PROFILES (tf-lab-*), custom builder & Neo4j edges
│   ├── target_server.py                   # Multi-topology simulator + Live UACRF provisioning (/admin/custom-terraform, /admin/provision-uacrf, /admin/purge-uacrf)
│   ├── probes.py                          # Chaos Toolkit Python probes (EDGE01, S05 Unknown, S10 OPA, S11, S08, S14)
│   └── actions.py                         # Chaos Toolkit Python actions (Toxiproxy toxics, Keycloak/OPA faults, graph drift)
├── case-studies/
│   ├── aws-retail-store/README.md         # Upstream helm/compose bridge for aws-containers/retail-store-sample-app
│   ├── gcp-online-boutique/README.md      # Upstream helm/k8s bridge for GoogleCloudPlatform/microservices-demo
│   └── azure-aks-store/README.md          # Upstream helm/k8s bridge for Azure-Samples/aks-store-demo
├── experiments/
│   ├── 01-telemetry-blackout-unknown.json
│   ├── 02-opa-outage-strict-fail-closed.json
│   ├── 03-keycloak-jwt-and-tenant-spoof.json
│   ├── 04-p2-graph-widening-invalidation.json
│   ├── 05-p5-shared-dependency-trap.json
│   ├── 06-p6-probe-failure-auto-rollback.json
│   ├── 07-s09-prompt-injection-and-ml-drift.json
│   ├── 08-cs-aws-retail-rds-and-mq-backpressure.json
│   ├── 09-cs-gcp-boutique-redis-and-ai-drift.json
│   ├── 10-cs-azure-aks-cosmos-throttle-and-p2-delta.json
│   ├── 11-dns-and-network-partition-failover.json
│   └── 12-container-and-infra-saturation-drill.json
├── run_sandbox.py                         # Runs Chaos Toolkit experiments, validates journals, exports HTML/MD/JSON scorecard
└── tests/
    └── test_chaos_sandbox.py              # Offline automated verification of all 12 Chaos Toolkit experiments & nonprod guard
```

---

## 5. Safety Guardrails & Scorecard Output

- **Strict Nonproduction / Staging Lock (`NONPROD_ONLY_GUARD`):** Both `:8490` UI controls (`POST /admin/target-mode` rejects `"production"` with `HTTP 400`) and layered chaos actions in `actions.py` enforce `environmentKind == "nonproduction"`. Governed Production assessments and approvals run strictly in the Operator Portal (`/control`, `/experiments`).
- **Zero-Assumption Blast Radius:** Every Chaos Toolkit JSON file declares mandatory `rollbacks` that automatically delete all Toxiproxy toxics (`chaos_latency`, `chaos_blackout`, `chaos_network_loss`, `chaos_dns_timeout`), restore fault flags, and reset simulator state even if an experiment aborts mid-run.
- **No Unintended Production Mutations:** Targets only sandbox URIs (`127.0.0.1` / `uacrf-chaos` network), filters auto-seeded simulator catalog rows out of the **Connected Service Override** dropdown, checks `UACRF_CHAOS_ALLOWED_HOSTS` before sending any fault action, and keeps Kubernetes/cloud Chaos Toolkit drivers (`pyproject.toml` `infra` extra) optional and separate from UACRF's read-only `S03` discovery credentials.
- **Executive Resilience Scorecard:** `run_sandbox.py` outputs a concise **Markdown + JSON + light-theme HTML Scorecard** (`infra/chaos/artifacts/scorecard.{md,json,html}`) capturing steady-state pass/fail across all 12 experiments, time-to-detect, policy gate verdict, recovery/compensation proof, and `S14` compliance control IDs (`DORA`, `SOC 2`, `ISO 22301`).
