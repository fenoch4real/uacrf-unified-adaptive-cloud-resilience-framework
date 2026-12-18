# UACRF — Unified Adaptive Cloud Resilience Framework

> **Why UACRF Exists:** Cloud teams suffer costly outages and multi-week audit fire drills because monitoring looks green while hidden cross-cloud dependencies fail, AI tools lack safe boundaries, and recovery scripts run unchecked. **UACRF solves this with an independent resilience control plane that stops blind automation on stale data (`UNKNOWN`), uncovers cross-cloud single points of failure before outages hit, gates every recovery behind policy and dual approval, and seals audit-ready proof automatically.**
>
> **Open Source (`AGPL-3.0`) & Dual-Licensed:** The core UACRF platform, `OPA` guardrails, Chaos Sandbox, and Helm charts are inspectable open-source software under **GNU AGPL v3.0** for security transparency and community self-hosting. **Commercial licenses** (for Managed SaaS, dedicated enterprise deployments, SLAs, and use free of AGPL share-alike obligations) are available separately.

> [!TIP]
> **Start Exploring:** Read the plain-English [Training Curriculum](docs/training/README.md), inspect system boundaries and APIs in the [Platform Reference](docs/Platform-reference.md), or browse the [Javadoc & Coding Reference](docs/javadoc/README.md).

---

## Core Guarantees & Problems Solved

Traditional monitoring answers *"what is each server doing right now?"*—not *"can our critical customer journeys survive a hidden cross-cloud or AI dependency failure safely, and can we prove it to auditors?"*

UACRF operates independently above **AWS, GCP, Azure, OCI, Kubernetes, and AI workloads** around one invariant: **Signals & AI Advise; Verified Policy Decides** ([`ADR-002`](docs/adr/ADR-002-advice-not-authority.md)).

* **Zero-Assumption Operational Truth (`GOV-TEL-001`):** Stale, missing, or synthetic telemetry immediately switches service state to amber **`UNKNOWN`**—refusing blind optimism when collectors lag or partition.
* **AI Advisory Separated from Change Authority:** Read-only advisory agents run behind prompt-injection guards and a **non-majority Critic Arbiter (`P7`)** so safety warnings cannot be outvoted; deterministic rules, `OPA`, and human approvals retain sole control.
* **Dual Custody & 8-Layer Recovery Proof (`P2`, `P3`, `P6`):** Enforces two-person approval (`403 SELF_APPROVAL_FORBIDDEN`), invalidates approvals if blast radius widens mid-flight (`409 WIDENING`), defaults recovery to Human-in-the-Loop (`DRY_RUN_SIMULATED` -> `confirm-manual`), and pairs optional Temporal automation with **8-layer cross-stack validation and automatic rollback**.
* **9-Domain Shared-Fate Detection (`P5`):** Maps multi-hop service and AI lineage in Neo4j `5.26` and checks failover separation across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR`.
* **Continuous Cryptographic Audit Proof (`P1`, `S14`):** Seals assessments and authorizations with RFC 8785 SHA-256 + RS256 signatures in immutable WORM storage, exporting **OSCAL `1.1.2`** crosswalks across **13 regulatory standards** alongside watermarked **External Assurance Rooms**.

---

## End-to-End Lifecycle & Operating Model

![UACRF Closed-Loop Operating Model & Critical Sector Map](docs/assets/uacrf-operating-landscape.svg)

*Click any ecosystem stage or sector blueprint below to expand implementation details:*

<details open>
<summary><strong>1. Tenant Isolation & Environments (<code>S01</code> · <code>S02</code>)</strong> — Strict RLS boundary across Sandbox and Production</summary>

Each tenant starts with two canonical environments enforced by PostgreSQL `17` `FORCE ROW LEVEL SECURITY`—**`Nonproduction Lab`** (`SANDBOX`, supporting both offline `SAMPLE_LOCAL` demo fixtures and live cloud connectors) and **`Production Boundary`** (`LIVE`, `APPROVAL_GATED`, blocking fixtures and flushes).

</details>

<details>
<summary><strong>2. Read-Only Discovery, PII Redaction & Customer Journeys (<code>S03</code> → <code>S02</code>)</strong> — Safe ingestion & business mapping</summary>

Least-privilege read-only connectors (`AWS`, `GCP`, `Azure`, `OCI`, `OpenTelemetry`) scrub sensitive fields prior to persistence (`PiiPhiScrubber`) and stage newly discovered services inside `/services#promotion-inbox` until human owners confirm criticality and link them to revenue/clinical workflows in `/journeys`.

</details>

<details>
<summary><strong>3. WORM Evidence & Single-Writer Neo4j Graph (<code>S04</code> → <code>S06</code>)</strong> — Anti-synthetic truth & topology integrity</summary>

`QualificationEngine` (`Patent 4`) rejects synthetic production fallbacks (`422 SYNTHETIC_FALLBACK_FORBIDDEN`) and seals authentic telemetry in immutable Object Lock storage, while the `graph` module inside `control-core` acts as the sole Neo4j `5.26` writer (`58` labels / `55` relationships) protected by `GraphDriftReconciler`.

</details>

<details>
<summary><strong>4. 9-Domain Path Assessment & Zero-Assumption Control Gate (<code>S07</code> · <code>S05</code> · <code>S10</code>)</strong> — Shared-fate & OPA custody</summary>

`PathIndependenceCertifier` evaluates failover separation across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR`, sealing RFC 8785 RS256 `DecisionEnvelope` dossiers (`P1`). Meanwhile, `CoreRuleEvaluator` drives the `/control` Fleet Heatmap and `OPA` evaluates `policies/baseline.rego` under zero-assumption policy rules before issuing single-use tokens (`P3`).

</details>

<details>
<summary><strong>5. Bounded Recovery, Guarded AI & Continuous Compliance (<code>S11</code> · <code>S09</code> · <code>S08</code> · <code>S14</code>)</strong> — Rollback, Critic dissent & OSCAL proof</summary>

Recovery defaults safely to Human-in-the-Loop confirmation (`DRY_RUN_SIMULATED` -> `confirm-manual`) or opt-in Temporal `1.25` workflows validated across all **8 stack layers** (`CrossLayerValidator`). Read-only multi-agent triage preserves blocking Critic dissent (`DeterministicArbiter`, `P7`), post-incident lessons pass two-person review (`AdaptationLifecycleService`), optional `Keras 3 + Ray` ML models stay behind `SHADOW` drift guards (`ml-trainer`), and the `reporting` module inside `control-core` exports OSCAL `1.1.2` / SOC 2 assurance packages (`S14`).

</details>

<details>
<summary><strong>6. Six Critical Sector Blueprints (<code>V4__sector_resilience_profiles.sql</code>)</strong> — Clamped autonomy & framework crosswalks</summary>

- **Financial Services:** Settlement integrity, dual approval (`Max Autonomy 3`), `SOC 2`, `EU DORA`, `PCI DSS v4.0`, `UK PRA / FCA / NYDFS`, `ISO 27001`.
- **Healthcare Systems:** Clinical continuity & PHI scrubbing (`Max Autonomy 2`), `HIPAA`, `ISO 42001`, `ISO 27001`, `NIST AI RMF / EU AI Act`, `SOC 2`.
- **Government Infrastructure:** Digital sovereignty & OSCAL sealing (`Max Autonomy 2`), `FedRAMP`, `NIST SSDF / SLSA`, `ISO 27001`, `ISO 22301`, `SOC 2`.
- **Telecommunications:** Regional latency continuity & mesh isolation (`Max Autonomy 3`), `EU NIS2 / NERC CIP`, `ISO 27001`, `ISO 22301`, `SOC 2`.
- **Energy & Industrial Systems:** IT/OT boundary zero-assumption controls (`Max Autonomy 2`), `EU NIS2 / NERC CIP`, `ISO 27001`, `ISO 22301`, `NIST SSDF / SLSA`.
- **General Enterprise Cloud:** Journey availability, path independence, and 8-layer auto-revert (`Max Autonomy 3`), `SOC 2`, `ISO 27001`, `GDPR / CCPA`, `ISO 42001`.

</details>

> **Honest Architectural Boundaries:** See [System Overview §5](docs/architecture/SYSTEM_OVERVIEW.md#5-how-uacrf-realizes-multi-layer-adaptive-closed-loop-governance) and [Platform Reference](docs/Platform-reference.md) for what runs live today versus opt-in HITL and `SHADOW` ML gates.

---

## Enterprise Adoption Stages

| Adoption Stage | Typical Packaging | Operational Outcome Delivered |
|---|---|---|
| **Stage 1 · Read-Only Visibility** | `SKU-ASSESS` + `SKU-SERVICES` | Zero-write scan of one critical journey, 9-axis `P5` shared-fate exposure audit, and RS256-sealed baseline report (`P1`). |
| **Stage 2 · 24/7 Control & Proof** | `SKU-CONTROL` + `SKU-EVIDENCE` | Real-time zero-assumption `UNKNOWN` detection, `/control` Fleet Heatmap, `OPA` gating, 13-framework OSCAL `1.1.2` crosswalks, and Assurance Rooms. |
| **Stage 3 · Bounded Recovery & Adaptation** | `SKU-RECOVER` + `SKU-ADAPTIVE` | Dual-approved recovery with `409 WIDENING` protection, Temporal auto-rollback, `Learn -> Adapt` governance, and `SHADOW`-guarded ML forecasting. |

---

## Repository Structure

| Path | Contents |
|---|---|
| [`services/`](services) | Java `25` Spring Boot platform (`control-core` **Spring Modulith** hosting `identity`, `catalog`, `evidence`, `graph`, `assessment`, `objectives`, `policy`, `knowledge`, `reporting`; isolated security pods `discovery`, `recovery`, `advisory`; `edge-gateway`; and React 19 `experience-ui`) plus optional Python [`ml-trainer`](services/ml-trainer) |
| [`libs/`](libs) | Shared Java libraries (`uacrf-contracts`, `uacrf-crypto`, `uacrf-outbox`) |
| [`policies/`](policies/baseline.rego) | Open Policy Agent (`OPA`) Rego guardrails enforcing zero-assumption authority |
| [`contracts/`](contracts) | Cross-service API & event contract specifications |
| [`infra/`](infra) | Nonproduction [Chaos Sandbox Workbench & Toolkit](infra/chaos/README.md) (`infra/chaos`), production [Helm chart](infra/helm/uacrf), OTel collector config, and [4-Cloud Terraform Lab](infra/terraform/complex-multicloud-lab/README.md) |
| [`docs/`](docs/README.md) | Master TOC, training curriculum, ADRs, UML diagrams, Javadoc guide, compliance specs, and traceability matrix |
| [`uacrf-website/`](uacrf-website/README.md) | Customer-facing Next.js showcase site & interactive browser simulation `/guide` |
| [`gtm-playbook/`](gtm-playbook) | Go-to-market onboarding templates and commercial runbooks |

---

## Quick Start *(Local / Nonproduction)*

### 1. Boot Backing Infrastructure Only
```bash
docker compose up -d postgres neo4j neo4j-init redpanda minio minio-init keycloak opa temporal otel-collector
```

### 2. Boot Live UACRF Control Plane + Nonproduction Chaos Workbench
Compiles all Java `25` runtime images (`control-core`, `discovery-service`, `recovery-service`, `advisory-service`, `edge-gateway`, `experience-ui`) via [`Dockerfile.service`](Dockerfile.service) (`eclipse-temurin:25-jre`) and starts backing infra, UACRF pods, and the nonproduction Chaos Workbench *(production clusters deploy [`infra/helm/uacrf`](infra/helm/uacrf) with OIDC/mTLS and without `chaos-workbench`)*:

```bash
docker compose --profile uacrf up -d --build
```

- **Edge Gateway:** `http://127.0.0.1:8080/actuator/health`
- **Operator Portal (`Control`, `Approvals`, `Assess`, `Connections`, `Recover`):** `http://127.0.0.1:8081`
- **Chaos Sandbox Workbench (`Nonproduction / Staging Only` · `Standalone` ↔ `Live UACRF :8080`):** `http://127.0.0.1:8490`
  *(Hosts all 5 sample application profiles, 4-cloud Terraform Multi-Cloud Lab presets `tf-lab-*`, Custom Terraform & Shared-Fate SPOF builder, and multi-layer fault drills; linked externally from non-production UACRF `/setup` and `/experiments` while keeping UACRF itself free of demo/testing configs. Production targeting is blocked by design.)*

*(Optional — enable the Python `Keras 3 + Ray` ML Trainer sidecar:)*
```bash
UACRF_ML_TRAINING_ENABLED=true docker compose --profile ml-training up -d ml-trainer
```

### 3. Verify Java Modules, Chaos Toolkit Suite, ML Sidecar & Website

```bash
# Build and verify all Java 25 modules (requires Docker socket for Testcontainers):
docker run --rm --add-host=host.docker.internal:host-gateway \
  -v "$PWD":/workspace -v "$HOME/.m2":/root/.m2 -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B verify

# Run all 12 Chaos Toolkit nonproduction experiments + pytest suite (infra/chaos/):
python3 -m venv infra/chaos/.venv
infra/chaos/.venv/bin/pip install -r infra/chaos/requirements.txt
(cd infra/chaos && .venv/bin/pytest -v)
infra/chaos/.venv/bin/python infra/chaos/run_sandbox.py --case-study all

# Verify Python ML Trainer sidecar (optional):
(cd services/ml-trainer && python3.12 -m venv .venv && .venv/bin/pip install -r requirements.txt && .venv/bin/pip install --no-build-isolation --no-deps -e . && .venv/bin/pytest -v tests)
```

See [`infra/chaos/README.md`](infra/chaos/README.md) for the standalone FastAPI workbench CLI, Toxiproxy bridge, optional `.[infra]` cloud/K8s Chaos Toolkit extras, and generated scorecards, and [`uacrf-website/README.md`](uacrf-website/README.md) to preview the Next.js marketing site (`:3000`).

---

## Documentation Hub

| Document Suite | Audience | Start Here |
|---|---|---|
| **Master Index** | Everyone | [Documentation Index](docs/README.md) |
| **Training Curriculum** | Beginners, Operators, Engineers, Auditors | [Training Overview](docs/training/README.md) |
| **Javadoc & Coding Guide** | Java & Python Engineers | [Javadoc Workspace Guide](docs/javadoc/README.md) |
| **Platform Reference** | Architects & Delivery Leads | [Platform Reference](docs/Platform-reference.md) |
| **Problems Solved & Benchmarks** | Executives, Security & Auditors | [Problems Solved & Benchmarks](docs/PROBLEMS_SOLVED_AND_BENCHMARKS.md) |
| **Diagrams (Class / Sequence / Activity)** | System & Security Architects | [Class](docs/diagrams/CLASS_DIAGRAMS.md) · [Sequence](docs/diagrams/SEQUENCE_DIAGRAMS.md) · [Activity](docs/diagrams/ACTIVITY_DIAGRAMS.md) |
| **Architecture Specs & ADRs** | Tech Leads & Security Reviewers | [System Overview](docs/architecture/SYSTEM_OVERVIEW.md) · [Tech Approach & CCF](docs/architecture/TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) · [Chaos Spec](docs/architecture/CHAOS_SIMULATION_SANDBOX_SPEC.md) · [ADR-001](docs/adr/ADR-001-polyglot-authority.md) |
| **Deployment & Rollout** | SREs, Cloud Admins, Compliance Leads | [External Rollout](docs/deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md) · [Local & Multi-Cloud Setup](docs/deployment/LOCAL_AND_TARGET_INFRA.md) · [4-Cloud Lab](infra/terraform/complex-multicloud-lab/README.md) · [Traceability Matrix](docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) |

---

## Publication

> Fabiyi, O. O., & Yeboah, M. M. (2026). [*UACRF: A Unified Adaptive Framework for Resilient AI-Cloud Systems Supporting Critical Digital Infrastructure*](https://nahdapublications.org/nid/nid/njbei.2026.0001). *NJBEI Review*, 1.0, 1–29. Published September 18, 2026. NID: `nid/njbei.2026.0001`.

---

## License & Dual-Licensing Model

Copyright (C) 2026 Oluwafemi O. Fabiyi.  
* **Open-Source Community License:** Licensed under the **GNU Affero General Public License v3.0 (`AGPL-3.0`)** — see [LICENSE](LICENSE) for full terms. Anyone may inspect, audit, modify, and self-host UACRF under `AGPL-3.0`.
* **Commercial & Managed SaaS License:** Organizations seeking hosted multi-tenant/dedicated SaaS, custom VPC or regulated air-gapped deployments without `AGPL-3.0` share-alike/source-disclosure obligations, or commercial support and SLAs can operate under a separate **UACRF Commercial License**.
