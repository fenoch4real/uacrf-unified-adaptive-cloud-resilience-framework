# UACRF Chaos & Multi-Cloud Simulation Sandbox Design Specification (`infra/chaos/`)

> **Purpose:** Provide a reproducible, safety-bounded **Chaos Toolkit (`chaostoolkit`) + Toxiproxy** simulation sandbox to prove **every core UACRF capability (`S01`–`S14`, `OPA`, `Keycloak OIDC`, `ml-trainer`, `P1`–`P7`)** under induced real faults—plus **four full shopping/commerce case studies** covering both UACRF's baseline **Northstar Checkout** workload and canonical open-source reference architectures from **AWS**, **Google Cloud**, and **Microsoft Azure**.

---

## 1. Architecture & Look-and-Feel (`Site-Consistent`)

![UACRF Chaos Simulation Sandbox & 4 Multi-Cloud Case Studies](../assets/uacrf-chaos-sandbox-blueprint.svg)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Runner["Chaos Toolkit Orchestrator (infra/chaos/run_sandbox.py)\nExecutes 12+ JSON Experiments & Generates Scorecard"]
    Toxi["Toxiproxy Fault Plane (:8474 Admin)\nLatency · Packet Loss · Blackhole · HTTP 500/429"]

    subgraph Targets["Configurable Commerce Case-Study Targets"]
        CS0["Case 0: Northstar Checkout (Baseline)\nCheckout · Payments · Shared IdP/KMS Stub"]
        CS1["Case 1: AWS Retail Store Sample App\nUI · Catalog · Cart/DynamoDB · Orders/RDS · RabbitMQ"]
        CS2["Case 2: GCP Online Boutique Microservices\nFrontend · Cart/Redis · Checkout · Payment · AI Recommender"]
        CS3["Case 3: Azure AKS Store Demo\nStore Front · Order · Service Bus · Cosmos DB · Azure OpenAI"]
    end

    subgraph ControlPlane["Live UACRF Control Plane (EDGE01 + S01..S14 + Sidecars)"]
        ING["S03 Discovery + S04 WORM Evidence + S06 Neo4j"]
        CTRL["S05 Core Rules + S07 P1/P5 + S10 Strict OPA + Keycloak JWT"]
        REC["S11 Temporal Saga + P6 8-Layer Validator + Auto-Undo"]
        LEARN["S08/S12 Learn->Adapt + S09 P7 Dissent + S14 Crosswalk & Evidence"]
    end

    Runner -->|"Inject / Remove Toxics & Faults"| Toxi
    Runner -->|"Trigger / Probe Capabilities"| CTRL
    Toxi -->|"Faulted Service & DB Hops"| Targets
    Targets -->|"OTel / Discovery Telemetry & Probe Status"| ING
    ING --> CTRL --> REC --> LEARN
    LEARN -.->|"Audit Journal + SOC 2 Manifest + Scorecard"| Runner

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Runner,Toxi triggerStyle;
    class ING,CTRL,REC coreStyle;
    class LEARN advisoryStyle;
    class CS0,CS1,CS2,CS3 storageStyle;
```

---

## 2. Two Execution Modes (Offline Local Fidelity + Live Upstream Overlay)

To make every case study runnable immediately on a single laptop **and** usable against real Kubernetes/cloud deployments:

1. **Mode 1 — Local Multi-Topology Simulator + Toxiproxy (`--mode local` default):**
   - A compact Python/FastAPI target cluster in `infra/chaos/target_app/` boots the selected case study's exact service graph (`northstar`, `aws-retail`, `gcp-boutique`, `azure-store`), routes inter-service/DB/queue calls through **Toxiproxy**, exposes synthetic `/checkout`, `/cart`, and `/health` probes, and streams realistic OpenTelemetry/discovery events to UACRF (`S03`).
   - Seeds the matching canonical `58`-label/`55`-relationship service topology into `S02` + `S06` (`Neo4j`), sector profile, SLOs (`S05`), and model cards (`S08`).
   - Can target either a live running UACRF stack (`EDGE01` `:8080` + `S01`–`S14` + `OPA` + `Keycloak`) or a standalone mock-free self-test mode when validating `infra/chaos/` in CI.
2. **Mode 2 — Upstream Reference Cluster Overlay (`--mode upstream`):**
   - Optional overlays under `infra/chaos/case-studies/<cloud>/` for targeting deployed upstream instances of:
     - **AWS Retail Store Sample App** (`aws-containers/retail-store-sample-app`)
     - **Google Cloud Online Boutique** (`GoogleCloudPlatform/microservices-demo`)
     - **Azure AKS Store Demo** (`Azure-Samples/aks-store-demo`)
   - Maps Chaos Toolkit Kubernetes/Toxiproxy actions against live pods/namespaces while UACRF evaluates the exact same `P1`–`P7` safety gates (`S10` OPA fail-closed, `P2` graph delta, `P6` probe rollback).

---

## 3. Four Supported Case Studies

| Case Study | Reference Architecture | Simulated Stack & Dependencies | Highlighted UACRF Proof Points |
|---|---|---|---|
| **0. Northstar Checkout *(Default)*** | UACRF Canonical Reference (`rev23`) | `checkout-svc`, `payment-api`, shared `idp-auth`, `kms-key`, `dns-primary` | Full `F01`–`F14` safety baseline (`UNKNOWN` on blackout, `OPA` strict fail-closed, Keycloak JWT tamper block, `P2`/`P3`/`P5`/`P6`/`P7`) |
| **1. AWS Retail Store** | `aws-containers/retail-store-sample-app` | `ui` → `checkout` → `orders` (`RDS Postgres`) + `carts` (`DynamoDB`) + `rabbitmq` + `catalog` (`MySQL`) | `RDS`/connection pool saturation via Toxiproxy, `RabbitMQ` DLQ backlog (`PLT-QUE-001`), `P5` shared KMS/AZ coupling detection across failover path, `S11` rollback + `P6` checkout journey probe |
| **2. GCP Online Boutique** | `GoogleCloudPlatform/microservices-demo` | `frontend` → `checkoutservice` → `cartservice` (`Redis`) + `paymentservice` + `currencyservice` + `recommendationservice` (`AI`) | `Redis` cart latency spike, `AI` recommendation subgroup drift (`S04` 6-aspect check + `S08` Model Card drift auto-demotion), `P7` Critic dissent when AI advisor downplays risk |
| **3. Azure AKS Store Demo** | `Azure-Samples/aks-store-demo` | `store-front` → `order-service` → `azure-service-bus` → `makeline-service` (`Cosmos DB`) + `product-service` (`Azure OpenAI`) | `Cosmos DB` 429 RU throttling, `Service Bus` queue stall, PII scrubbing on order telemetry (`S03`), mid-approval graph fan-out triggering `P2` `409 MATERIAL_GRAPH_DELTA_INVALIDATED`, `S12` `Learn -> Adapt` proposal closure |

---

## 4. Planned Directory Layout & Artifacts (`infra/chaos/`)

```text
infra/chaos/
├── README.md                              # Quickstart for local simulator, Docker/Toxiproxy & upstream apps
├── requirements.txt                       # chaostoolkit, httpx, fastapi, uvicorn, pydantic, pytest
├── docker-compose.chaos.yml               # Toxiproxy + UACRF Target Simulator + optional upstream profiles
├── uacrf_chaos/
│   ├── __init__.py
│   ├── profiles.py                        # Canonical topologies & SLO specs for Northstar + AWS/GCP/Azure apps
│   ├── target_server.py                   # Multi-case-study HTTP service graph + telemetry emitter + probes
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
│   └── 10-cs-azure-aks-cosmos-throttle-and-p2-delta.json
├── run_sandbox.py                         # Runs Chaos Toolkit experiments, validates journals, exports HTML/MD/JSON scorecard
└── tests/
    └── test_chaos_sandbox.py              # Offline automated verification of all 10 Chaos Toolkit experiments
```

---

## 5. Safety Guardrails & Scorecard Output

- **Fail-Closed Blast Radius:** Every Chaos Toolkit JSON file declares mandatory `rollbacks` that automatically delete all Toxiproxy toxics, unpause any paused dev containers, and reset temporary simulator flags even if an experiment aborts mid-run.
- **No Unintended Production Mutations:** Targets only sandbox URIs (`127.0.0.1` / `uacrf-chaos` network) and checks a required safety header/marker (`UACRF_CHAOS_ALLOWED_HOSTS`) before sending any fault action.
- **Executive Resilience Scorecard:** `run_sandbox.py` outputs a concise **Markdown + JSON + light-theme HTML Scorecard** (`infra/chaos/artifacts/scorecard.{md,json,html}`) capturing steady-state pass/fail, time-to-detect, policy gate verdict, recovery/compensation proof, and `S14` compliance control IDs (`DORA`, `SOC 2`, `ISO 22301`).
