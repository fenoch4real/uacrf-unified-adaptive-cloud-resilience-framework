# UACRF — Unified Adaptive Cloud Resilience Framework

> **In One Sentence:** UACRF is an enterprise multi-cloud resilience and governance control plane that turns distributed infrastructure telemetry into **cryptographically verified truth, deterministic risk decisions, dual-approved failover, and audit-ready regulatory evidence** across **AWS, GCP, Azure, OCI, Kubernetes, and AI workloads**.
>
> **Open Source (`AGPL-3.0`) & Dual-Licensed:** The core UACRF platform, `OPA` guardrails, Chaos Sandbox, and Helm charts are inspectable open-source software under **GNU AGPL v3.0** for security transparency and community self-hosting. **Commercial licenses** (for Managed SaaS, dedicated enterprise deployments, SLAs, and use free of AGPL share-alike obligations) are available separately.

> [!TIP]
> **Start Exploring:** Read our plain-English [Training Curriculum](docs/training/README.md), review system design & API boundaries in the [Platform Reference](docs/Platform-reference.md), or inspect the [Javadoc & Coding Reference](docs/javadoc/README.md).

---

## What UACRF Solves & Why It Exists

Modern digital enterprises already invest heavily in monitoring dashboards, ticketing queues, and infrastructure automation—yet major cloud outages, failed failovers, AI incidents, and multi-week compliance audits continue to expose revenue and trust. Traditional observability tools answer *"what is each server doing right now?"*, not *"can our critical customer checkout survive a hidden dependency failure safely, and can we prove it to auditors?"*

UACRF sits **above** existing cloud providers and monitoring stacks as an **out-of-band, fail-closed resilience authority**—built for both **self-serve platform teams** onboarding in minutes and **enterprise governance programs** operating across regulated multi-cloud estates—around one non-negotiable invariant: **Advice Is Never Authority.**

* **Turn Unverified Green Dashboards Into Fail-Closed Operational Truth:** When telemetry collectors lag or networks partition, passive monitoring dashboards often display stale green metrics or rely on synthetic heartbeats. UACRF refuses to guess: stale, missing, or synthetic data immediately forces service status to amber **`UNKNOWN`** (`GOV-TEL-001`) so neither operators nor automation act on blind optimism.
* **Separate AI Recommendations From Production Change Authority:** Generative AI speeds up incident triage, yet security and risk leaders cannot hand unchecked mutation rights to probabilistic models or unvetted scripts. Under **`Advice Is Never Authority` (`ADR-002`)**, advisory agents operate strictly read-only behind prompt-injection firewalls and a **non-majority Critic Arbiter** so blocking safety warnings are never outvoted—leaving deterministic Core Rules, Open Policy Agent (`OPA`), and human sign-off in control.
* **Prove End-to-End Customer Recovery Beyond Infrastructure "200 OK":** A restarted container or cloud API `"200 OK"` does not prove that checkout, claims processing, or clinical intake actually work. UACRF enforces **two-person approval** (`403 SELF_APPROVAL_FORBIDDEN`), cancels stale approvals whenever blast radius widens mid-flight (`409 WIDENING`), defaults safely to Human-in-the-Loop verification (`PROPOSED_AWAITING_HUMAN` -> **Confirm & Verify**), and pairs opt-in Temporal automation with an **8-layer validation and automatic rollback loop**.
* **Uncover Cross-Cloud & AI Single Points of Failure Before Outages Strike:** Deploying active-active clusters across separate regions still fails when both silently share one Identity Provider (`IdP`), KMS encryption key, DNS zone, CI pipeline, or upstream LLM endpoint. UACRF continuously maps multi-hop service and AI dependencies inside Neo4j, evaluates failover separation across **nine failure correlation domains**, and enforces Shift-Left CI/CD checks before changes reach production.
* **Turn Multi-Week Compliance Audits Into Continuous Cryptographic Proof:** Engineering teams lose hundreds of hours gathering static screenshots every quarter while auditors still question post-outage timelines. UACRF seals every readiness check and operational hold automatically under RFC 8785 SHA-256 + RS256 signatures in immutable WORM storage—exporting machine-readable **OSCAL `1.1.2`** packages across **13 regulatory standards** alongside watermarked **External Assurance Rooms**.

---

## How UACRF Operates End to End

Rather than bolting scripts onto disconnected monitoring alerts, UACRF connects resilience, execution governance, and regulatory proof inside one **multi-layer, adaptive, closed-loop** lifecycle:

1. **Tenant Isolation & Industry Guardrails (`S01`, `S02`):** Organizations provision strictly isolated `SANDBOX` and `LIVE PRODUCTION` environments backed by PostgreSQL `17` `FORCE ROW LEVEL SECURITY` and lock one of **five Critical Sector profiles** (`Financial Services`, `Healthcare`, `Government`, `Telecommunications`, `Energy & Industrial`, or `General Enterprise`), clamping maximum automation autonomy to industry risk tolerances (`Levels 0–4`).
2. **Read-Only Discovery, PII Redaction & Customer Journey Mapping (`S03` → `S02`):** Least-privilege read-only connectors (`AWS`, `GCP`, `Azure`, `OCI`, and `OpenTelemetry`) scan live workloads while scrubbing sensitive PII/PHI prior to disk persistence (`PiiPhiScrubber`). Newly discovered workloads pause inside the **Promotion Inbox** (`/services#promotion-inbox`) until human owners confirm criticality and link services directly to business workflows (`/journeys`).
3. **WORM Evidence Qualification & Single-Writer Graph Governance (`S04` → `S06`):** `QualificationEngine` (`Patent 4`) rejects synthetic fallbacks (`422 SYNTHETIC_FALLBACK_FORBIDDEN`), expires stale batches cleanly, and seals authentic payloads in WORM Object Lock storage. `graph-service` acts as the sole Neo4j `5.26` writer (`58` labels / `55` relationships) while `GraphDriftReconciler` detects any unauthorized out-of-band graph edits (`DRIFTED` vs. `PROJECTED`).
4. **9-Axis Assessment, Deterministic Rules & Sealed Proof (`S07`, `S05`, `P1`, `P5`):** `PathIndependenceCertifier` audits failover routes across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR`, sealing dossiers as tamper-evident RFC 8785 RS256 `DecisionEnvelope`s (`P1`). Meanwhile, `CoreRuleEvaluator` drives the `/control` Fleet Heatmap across Infrastructure, Platform, Application, Data, Security, Governance, and AI layers deterministically.
5. **Fail-Closed Policy Gate, Human-in-the-Loop Recovery & Temporal Rollback (`S10` → `S11`, `P2`, `P3`, `P6`):** `OPA` evaluates `policies/baseline.rego` fail-closed (returning `422` if unreachable), enforces two-person custody (`/control/approvals`), invalidates widened graphs (`409 WIDENING`), and issues single-use authorizations (`P3`). By default (`DRY_RUN_SIMULATED`), `S11` records a scoped **Human-in-the-Loop recovery proposal (`PROPOSED_AWAITING_HUMAN`)** that an engineer executes manually and confirms back on `/recover` (`confirm-manual`) alongside live read-only `S05` health checks; when separate live credentials and tenant toggles are enabled, `S11` orchestrates Temporal `1.25` crash-proof sagas validated across all **8 stack layers** (`CrossLayerValidator`) before finalizing.
6. **Dissent-Preserving AI, Dual-Reviewed Learning & Continuous Compliance (`S09`, `S08`, `ml-trainer`, `S14`, `P7`):** Internal multi-agent triage preserves blocking Critic dissent (`DeterministicArbiter`), post-incident lessons close into two-person approved `POLICY_THRESHOLD`, `RUNBOOK`, or `FAULT_DRILL` improvements (`AdaptationLifecycleService`), optional `Keras 3` + `Ray` sidecars remain toggle-gated behind `SHADOW` drift guards (`MlPromotionService`), and `reporting-service` delivers 13-framework OSCAL crosswalks alongside billing-isolated FinOps (`S14`).

### Closed-Loop Operating Model & Critical Sector Architecture

![UACRF Closed-Loop Operating Model & Critical Sector Map](docs/assets/uacrf-operating-landscape.svg)

> **Architectural Proof & Honest Boundaries:** See [System Overview §5](docs/architecture/SYSTEM_OVERVIEW.md#5-how-uacrf-realizes-multi-layer-adaptive-closed-loop-governance) for the module-by-module proof matrix (*Multi-Layer*, *Closed-Loop*, *Adaptive*) and the [Platform Reference](docs/Platform-reference.md) for what runs live today versus opt-in HITL and `SHADOW` ML gates.

---

## Adoption Stages & Platform Architecture

UACRF aligns technical capability directly to enterprise adoption stages so teams prove value **without Day-1 production write access**:

| Adoption Stage | Typical Packaging | Operational Outcome Delivered |
|---|---|---|
| **Stage 1 · Read-Only Visibility** | `SKU-ASSESS` + `SKU-SERVICES` | Zero-write read-only scan of one critical customer journey, 9-axis `P5` shared-fate exposure audit, and RS256 sealed baseline report (`P1`). |
| **Stage 2 · 24/7 Control & Continuous Proof** | `SKU-CONTROL` + `SKU-EVIDENCE` | Real-time fail-closed `UNKNOWN` detection, `/control` Fleet Heatmap, `OPA` gating, 13-framework OSCAL `1.1.2` crosswalks, and watermarked Assurance Rooms. |
| **Stage 3 · Bounded Recovery & Learning** | `SKU-RECOVER` + `SKU-ADAPTIVE` | Two-person recovery approvals with `409 WIDENING` protection, Temporal auto-rollback, `Learn → Adapt` governance, and guarded `SHADOW` ML forecasting. |

The platform spans **14 core Java `25` microservices**, **PostgreSQL `17`** (schema-per-service + `FORCE ROW LEVEL SECURITY` + Transactional Outbox), **Neo4j `5.26`**, **Kafka / Redpanda**, **MinIO / Cloud Object Lock WORM**, **Keycloak `26`**, **Open Policy Agent `1.0`**, **Temporal `1.25`**, **OpenTelemetry Collector**, an operational Thymeleaf portal (`services/experience-ui` behind `EDGE01`), an interactive **Chaos Sandbox Workbench** (`infra/chaos` for non-prod evaluation), an optional **Python `Keras 3 + Ray`** ML sidecar (`services/ml-trainer`, off by default), and a separate customer-facing showcase & guide (`uacrf-website/`).

---

## Documentation Hub

| Document Suite | Audience | Start Here |
|---|---|---|
| **Master Table of Contents** | Everyone (Organized Index of All Docs) | [Documentation Index](docs/README.md) |
| **Training Curriculum** | Beginners, Operators, Engineers, Auditors | [Training Overview](docs/training/README.md) |
| **Javadoc & Coding Concepts** | Java & Python Engineers, Reviewers | [Javadoc Workspace Guide](docs/javadoc/README.md) |
| **Platform Reference & Module Map** | Architects, Product & Delivery Leads | [Platform Reference](docs/Platform-reference.md) |
| **10 Problems Solved & Industry Benchmarks** | Executives, Security Reviewers & Auditors | [Problems Solved & Benchmarks](docs/PROBLEMS_SOLVED_AND_BENCHMARKS.md) |
| **Diagrams (Class / Sequence / Activity)** | System & Security Architects | [Class](docs/diagrams/CLASS_DIAGRAMS.md) · [Sequence](docs/diagrams/SEQUENCE_DIAGRAMS.md) · [Activity](docs/diagrams/ACTIVITY_DIAGRAMS.md) |
| **Architecture Specs & ADRs** | Tech Leads & Security Reviewers | [System Overview](docs/architecture/SYSTEM_OVERVIEW.md) · [Tech Approach & CCF](docs/architecture/TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) · [ADR-001](docs/adr/ADR-001-polyglot-authority.md) |
| **External Rollout & Pending Work** | SREs, Cloud Admins, Compliance Leads | [External Rollout Approach](docs/deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md) · [Local & Multi-Cloud Setup](docs/deployment/LOCAL_AND_TARGET_INFRA.md) · [4-Cloud Complex Lab](infra/terraform/complex-multicloud-lab/README.md) · [Traceability Matrix](docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) |

---

## Publication

> Fabiyi, O. O., & Yeboah, M. M. (2026). [*UACRF: A Unified Adaptive Framework for Resilient AI-Cloud Systems Supporting Critical Digital Infrastructure*](https://nahdapublications.org/nid/nid/njbei.2026.0001). *NJBEI Review*, 1.0, 1–29. Published September 18, 2026. NID: `nid/njbei.2026.0001`.

---

## Quick Start

### 1. Option A · Boot Backing Infrastructure Only (Postgres, Neo4j, OPA, Kafka, Keycloak, Temporal, OTel)
```bash
docker compose up -d postgres neo4j neo4j-init redpanda minio minio-init keycloak opa temporal otel-collector
```

### 2. Option B · Boot Live UACRF Control Plane + Interactive Chaos Workbench *(Local / Non-Prod Evaluation)*
Starts the core infrastructure, compiles the Java `25` services via [`Dockerfile.service`](Dockerfile.service) (`eclipse-temurin:25-jre`), and boots all `14` UACRF microservices plus the interactive chaos workbench end-to-end *(production clusters deploy [`infra/helm/uacrf`](infra/helm/uacrf) with strict OIDC/mTLS and without `chaos-workbench`)*:
```bash
# Boot all 14 UACRF microservices + backing infra + Interactive Chaos Workbench (:8490):
docker compose --profile uacrf up -d --build
```
- **UACRF Edge Gateway:** `http://127.0.0.1:8080/actuator/health`
- **UACRF Operator Portal (`Control`, `Approvals`, `Assess`, `Advisory`, `Recover`):** `http://127.0.0.1:8081`
- **Interactive Chaos Sandbox Workbench (`Nonproduction / Staging Only` · `Standalone` ↔ `Live UACRF :8080`):** `http://127.0.0.1:8490`
  *(Supports DNS, network packet loss, container/compute saturation, cloud connector auth/blindspot drills across Northstar, AWS, GCP, Azure, and OCI case studies plus live Nonproduction Lab connections; Production chaos targeting is disabled by design.)*

*(Optional — enable the separate Python Keras 3 + Ray ML Trainer container as well:)*
```bash
UACRF_ML_TRAINING_ENABLED=true docker compose --profile ml-training up -d ml-trainer
```

### 3. Build & Verify Java Modules (Java `25` via Dockerized Maven)
```bash
docker run --rm \
  --add-host=host.docker.internal:host-gateway \
  -v "$PWD":/workspace \
  -v "$HOME/.m2":/root/.m2 \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal \
  -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B verify
```

### 4. Run Automated Chaos Toolkit Suite (`12` Nonproduction Experiments · `infra/chaos/`)
```bash
python3 -m venv infra/chaos/.venv
infra/chaos/.venv/bin/pip install -r infra/chaos/requirements.txt
(cd infra/chaos && .venv/bin/pytest -v)
infra/chaos/.venv/bin/python infra/chaos/run_sandbox.py --case-study all
```
See [`infra/chaos/README.md`](infra/chaos/README.md) for the standalone FastAPI workbench CLI and HTML/MD/JSON scorecard outputs.

### 5. Verify Python ML Sidecar (`services/ml-trainer`, Optional)
```bash
cd services/ml-trainer
python3.12 -m venv .venv
.venv/bin/pip install -r requirements.txt && .venv/bin/pip install --no-build-isolation --no-deps -e .
.venv/bin/pytest -v tests
```

---

## License & Dual-Licensing Model

Copyright (C) 2026 Oluwafemi O. Fabiyi.  
* **Open-Source Community License:** Licensed under the **GNU Affero General Public License v3.0 (`AGPL-3.0`)** — see [LICENSE](LICENSE) for full terms. Anyone may inspect, audit, modify, and self-host UACRF under `AGPL-3.0`.
* **Commercial & Managed SaaS License:** Organizations seeking hosted multi-tenant/dedicated SaaS, custom VPC or regulated air-gapped deployments without `AGPL-3.0` share-alike/source-disclosure obligations, or commercial support and SLAs can operate under a separate **UACRF Commercial License**.
