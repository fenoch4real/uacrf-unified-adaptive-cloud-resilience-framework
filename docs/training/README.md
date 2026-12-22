# UACRF Zero-to-Expert Training Curriculum (Novice to Principal Practitioner)

> **Purpose:** Take any reader—even an **absolute novice with zero prior cloud, coding, or resilience background**—step by step through everyday analogies, live UI click-throughs, APIs, security controls, and production Kubernetes/multi-cloud operations all the way to **expert UACRF practitioner**.
> **Navigation:** **[Documentation Hub](../README.md)** · **[Platform Reference & Pending Work](../Platform-reference.md)** · **[Start at Module 0](00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md)**

---

## 1. Visual Skill Ladder & Curriculum Map (Modules `00` → `05`)

Follow modules strictly from left to right if you are new, or jump directly to your track below:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 36, 'rankSpacing': 44, 'padding': 16, 'htmlLabels': true}}}%%
flowchart LR
    M0["Level 0: Start Here\nCloud, APIs & Glossary\n(00 Primer)"] --> M1["Level 1: Foundations\nWhy UACRF Exists\n(01 Pillars & SKUs)"]
    M1 --> M2["Level 2A: Truth & Map\nDiscovery, WORM & Graph\n(S01–S06)"]
    M2 --> M3["Level 2B: Gate & Act\nRules, OPA & Temporal\n(S05, S07, S10, S11)"]
    M3 --> M4["Level 3: AI & Audit\nAdvisory, ML, OSCAL & Lab\n(S08, S09, S12–S14, UI)"]
    M4 --> M5["Level 4–5: Expert Mastery\nHelm, Rego, Multi-Cloud & Drills\n(05 Production Ops)"]

    classDef safeStyle fill:#ecfdf5,stroke:#059669,color:#065f46,stroke-width:1.5px;
    classDef infoStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    class M0,M1 infoStyle;
    class M2,M3,M4 triggerStyle;
    class M5 safeStyle;
```

### Complete 6-Module Syllabus

| Level | Module | What You Will Master | Time | Prerequisites |
|---|---|---|---|---|
| **Level 0** | **[00 · Start Here: Cloud, Microservices & Resilience Primer](00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md)** | Servers, APIs, HTTP codes, Docker, Databases vs. Graphs, Queues, `SLI`/`SLO`/`RTO`/`RPO`, **10-min Live UI Tour**, Complete Glossary (`S01`–`S14`, `P1`–`P7`), & 5-question Quiz | `30 min` | **None** |
| **Level 1** | **[01 · Foundations & Why UACRF Exists](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md)** | Why stale dashboards fail, 4 Core Safety Pillars (`Advice != Authority`, Zero-Assumption `UNKNOWN`, Polyglot Data, Two-Person Custody), Stage 1–3 Maturity, `7` Product SKUs, RLS + Outbox, & Quiz | `35 min` | Module 00 |
| **Level 2A** | **[02 · Ingestion, Evidence, Sectors & Graph (`S01`–`S06`)](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md)** | Identity delegation (`S01`), **6 Sector Profiles (`S02`)**, 4-Cloud read-only polling & PII scrubbing (`S03`), WORM truth & zero synthetic fallback (`S04`), `Neo4jGraphGateway` & `DRIFTED` freeze (`S06`), & Quiz | `45 min` | Module 01 |
| **Level 2B** | **[03 · Rules, Assessments, Policy & Recovery (`S05`, `S07`, `S10`, `S11`)](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md)** | Objective health rules (`S05`), `P5` hidden shared-fate check & `P1` sealed envelopes (`S07`), zero-assumption `OPA` & `P2`/`P3`/Break-Glass (`S10`), Temporal 8-layer auto-undo (`S11`, `P6`), & Quiz | `50 min` | Module 02 |
| **Level 3** | **[04 · AI Safety, Quantitative ML, Adaptation, OSCAL & Full Lab](04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md)** | Multi-agent dissent (`S09` `P7`), `Learn -> Adapt` lifecycle (`S08`), shadow risk & Keras 3 / Ray drift demotion (`S12`/`S13`/`ml-trainer`), `S14` OSCAL `1.1.2` / `13` regulations, Dual Browser/API End-to-End Lab, & Quiz | `60 min` | Module 03 |
| **Level 4–5** | **[05 · Expert Mastery: Production Helm, Rego, Multi-Cloud & Incident Playbooks](05_EXPERT_PRODUCTION_ARCHITECTURE_OPERATIONS_AND_MASTERY.md)** | Helm chart + Istio STRICT mTLS (`infra/helm/uacrf`), custom `OPA` Rego authoring, `AWS SigV4`/`GCP`/`Azure`/`OCI` auth internals, Postgres `FORCE RLS` & pool sizing (`max_connections=300`), `backup-and-pitr.sh` & `k6`, Incident Playbook, & **Capstone Challenge** | `60 min` | Modules 01–04 |

---

## 2. Role-Based Learning Paths (Application, Assessment & Advisory Personas)

Pick your persona track below across **Application Operators**, **Assessment & Advisory Consultants**, and **Governance / Executive Stakeholders**:

| Persona Group & Role | Target Outcome & Portal Focus | Recommended Sequence | Practical Checkpoint |
|---|---|---|---|
| **Absolute Novice / Business Stakeholder** *(Product / BIA Owner)* | Understand cloud/AI risk in plain English, author Customer Journey steps & `$ / hr` BIA drafts (`/journeys`), explore `:8490` safely | **`00 -> 01 -> 04 (Path A Visual Lab)`** | Complete Quizzes `00`–`01` and run a Journey + BIA walkthrough on `:8081` |
| **Application · Platform / SRE Operator** *(e.g., Daniel Reed)* | Wire read-only connectors (`/settings/connections`), promote services (`/services`), triage `UNKNOWN`/`CRITICAL` (`/control`), run `DRY_RUN_SIMULATED` (`/recover`) | **`00 (§3B–5) -> 01 -> 02 -> 03 -> 04 (Lab) -> 05 (§6)`** | Triage multi-cloud faults, inspect 19-node `/dependencies`, execute staging `DRY_RUN` |
| **Application · 2nd-Person Security Approver** *(e.g., Maya Chen / SecOps)* | Enforce Two-Person Custody (`/control/approvals`), `OPA` strict fail-safe rules, `409 WIDENING`, Break-Glass audits, & 2nd-person BIA sign-off | **`01 -> 02 (§2, §5) -> 03 (§4–5) -> 05 (§2 Rego)`** | Verify `403 SELF_REVIEW_PROHIBITED`, `409 WIDENING`, & approve a control proposal |
| **Application · AI Safety & MLOps Lead** | Govern normalized multi-cloud AI workloads (`/agents`), verify deterministic fallback proofs (`/ai-dependencies`), manage `SHADOW` cards (`/models`) & `P7` dissent (`/advisory`) | **`01 -> 02 (§3, §5) -> 04 (§1–4) -> 05 (§1)`** | Confirm `QUALIFIED` fallback aspects, test `422` injection block & `> 0.15` drift demotion |
| **Application · Compliance Lead & External Auditor** *(GRC / CPA / 3PAO)* | Verify `WORM` integrity (`/evidence`), `P1` sealed `DecisionEnvelope`s (`/assess`), `13`-framework crosswalks & `OSCAL 1.1.2` Assurance Rooms (`/assurance`) | **`00 (§5) -> 01 -> 02 (§5) -> 03 (§3) -> 04 (§4)`** | Export `24h` Assurance Room pack (`/assurance`), run `/v1/decision-replays` |
| **Assessment & Advisory · Solutions Architect / Consultant** | Lead `SKU-ASSESS` Read-Only Diagnostics, enforce `uacrf_*` IaC tagging, facilitate 60-min Journey/BIA Workshops, & deliver Week-2 `M2` Readouts across Tiers 1–4 | **`00 (§3B) -> 01 -> 02 -> 03 -> 04 -> 05` + [Rollout Runbook](../deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md)** | Complete Week 1–2 diagnostic flow, `P5` SPOF audit, & all Module 05 Capstones |
| **Platform / Backend Engineer & Principal Architect** | Extend Java `25` (`S01`–`S14`), Python `ml-trainer`, `FORCE RLS`, Kafka Outbox, Helm/Istio mTLS, `verify-pitr-restore.sh` & `k6` SLAs | **`01 -> 02 -> 03 -> 04 -> 05` + [Javadoc Hub](../javadoc/README.md)** | Pass `mvn -B verify`, `verify-pitr-restore.sh`, `k6`, & Module 05 Capstone |

---

## 3. Running Your Live Local Training Lab (`docker-compose.yml`)

Every command and UI walkthrough in Modules `00`–`05` works on your local workstation using `--profile uacrf`:

```bash
# 1. Start the entire UACRF stack (Spring Modulith control-core + isolated trust services + infra + Chaos Workbench :8490)
# First build compiles the Java runtime images cleanly; wait ~60s for health checks:
docker compose --profile uacrf up -d --build

# 2. Verify all containers are healthy (postgres, neo4j, opa, keycloak, control-core, discovery, recovery, advisory, edge-gateway, experience-ui, chaos-workbench)
docker compose --profile uacrf ps

# 3. Open your training browser tabs:
#    Operator Portal (UX01):       http://127.0.0.1:8081/
#    Chaos Simulation Workbench:   http://127.0.0.1:8490/
#    API Edge Gateway (EDGE01):    http://127.0.0.1:8080/actuator/health
```

> [!TIP]
> **Optional ML Sidecar Profile:** Want to test the `Keras 3 + Ray` Python sidecar (`ml-trainer`)? Run `docker compose --profile uacrf --profile ml-training up -d --build`. (`otel-collector` on `:4317/:4318` starts automatically without an extra profile.) When finished studying, run `docker compose --profile uacrf down` (add `-v` only if you want to erase local lab databases and start clean).

### Complete Local Port Reference (`docker-compose.yml`)

| Service / Container | Code / Role | Host Port | Primary Use During Training |
|---|---|---|---|
| `uacrf-experience-ui` | `UX01` (`Operator Portal`) | `8081` | **Your main browser console** (`React 19 + Tailwind v4 + React Flow` SPA: `/journeys`, `/control`, `/advisory`, `/assurance`) |
| `uacrf-edge-gateway` | `EDGE01` (`Edge Gateway`) | `8080` | Central JWT-enforced API entry point (`GET/POST /v1/...`) |
| `uacrf-chaos-workbench` | `Chaos Workbench` (`live` mode) | `8490` | One-click multi-cloud case studies (`northstar`, `aws-retail`, `gcp-boutique`, `azure-store`) |
| `uacrf-control-core` | `control-core` (**Spring Modulith**: `S01`, `S02`, `S04`, `S05`, `S06`, `S07`, `S08/12/13`, `S10`, `S14`) | `8096` (host) -> `8082` | Unified JVM hosting 9 schema-isolated governance modules (`identity`, `catalog`, `evidence`, `graph`, `objectives`, `assessment`, `policy`, `knowledge`, `reporting`) |
| `uacrf-discovery-service` | `S03` (`4-Cloud & Telemetry Pollers`) | `8084` | Isolated read-only ingestion pod (`GCP`/`AWS`/`Azure`/`OCI`/`Prometheus`/`Datadog`/`PagerDuty`/`Traversal`/`OTel` + PII scrubbers) |
| `uacrf-recovery-service` | `S11` (`Temporal Orchestrator`) | `8095` (host) -> `8090` | Isolated durable recovery execution & `P6` 8-layer auto-rollback pod |
| `uacrf-advisory-service` | `S09` (`AI Advisory & P7`) | `8092` | Isolated multi-agent briefings, prompt firewall (`422`), Critic dissent pod |
| `uacrf-ml-trainer` *(profile `ml-training`)* | `Keras 3 + Ray` (`Python 3.12`) | `8094` | Shadow outage forecasting + drift auto-demotion |
| **PostgreSQL 17 (`max_connections=300`)** | Canonical System-of-Record | `5432` | Multi-schema relational state + `FORCE RLS` + Outbox tables |
| **Neo4j 5.26** | Live Topology Graph | `7474` / `7687` | Browser graph explorer (`7474`) & Bolt driver (`7687`) |
| **OPA `1.0.0`** | Policy Engine (`Rego v1`) | `8181` | Evaluates `policies/baseline.rego` (`zero-assumption`) |
| **Keycloak** | Local Identity Provider (`OIDC`) | `8180` | Issues signed JWT badges (`uacrf` realm) |
| **Redpanda / LocalStack S3 / Temporal / OTel** | Backing Event, WORM, Workflow & Telemetry Mesh | `19092` / `9000` *(->`4566`)* / `7233` / `4317,4318` | Kafka broker, S3 Object Lock WORM, Temporal gRPC (`7233`), OTLP ingest |
