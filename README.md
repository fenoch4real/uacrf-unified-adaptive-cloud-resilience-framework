# UACRF — Unified Adaptive Cloud Resilience Framework

> **In One Sentence:** UACRF is a multi-cloud resilience control plane that turns scattered cloud telemetry into **verified maps, deterministic risk rules, two-person recovery approvals, and tamper-proof audit evidence**—spanning `AWS`, `GCP`, `Azure`, `OCI`, `Kubernetes`, and protected `AI` agents.

> [!TIP]
> **New to UACRF?** Start with our plain-English [Training Curriculum](docs/training/README.md), browse every class and table in the [Javadoc & Coding Reference](docs/javadoc/README.md), or inspect live progress in the [Platform Reference](docs/Platform-reference.md).

---

## Why UACRF Exists (The Real-World Problem)

Modern enterprise systems run across multiple cloud providers, microservices, third-party APIs, and AI agents. When something goes wrong at 2:00 AM, standard tools break down in five predictable ways:

1. **Blind Monitoring Lies:** Infrastructure charts track isolated CPU or pod metrics without showing *which customer journeys* are failing—or quietly show "green" when collectors stop reporting.
2. **Advice Gets Confused with Authority:** Teams and AI copilots often treat an unverified runbook or LLM summary as proof of readiness, triggering blind rollbacks that widen the outage.
3. **"200 OK" Doesn't Mean Customers Recovered:** A cloud provider can acknowledge a failover while logins, feature freshness, or checkout transactions are still broken.
4. **Hidden Single Points of Failure:** Primary and backup regions frequently collapse together because they secretly share the same Identity Provider (`IdP`), `KMS` encryption key, `DNS` provider, or third-party vendor.
5. **Painful Post-Outage Audits:** After an incident, proving to regulators (*SOC 2, ISO 27001/22301/42001, EU DORA, PCI DSS, HIPAA, FedRAMP*) who approved what—and that logs weren't edited—is slow and error-prone.

---

## How UACRF Solves It

UACRF enforces one simple architectural golden rule: **Advice Is Never Authority.**

- **Polyglot System of Record (`ADR-001`):** **PostgreSQL `17`** (with `FORCE ROW LEVEL SECURITY` and Transactional Outbox) owns tenants, approvals, rules, and single-use nonces; **Neo4j `5.26`** (`S06` sole writer) holds the `58`-node / `55`-relationship dependency map; **WORM Object Storage** locks immutable evidence; **Open Policy Agent (`OPA`)** enforces declarative guardrails; and **Temporal `1.25`** coordinates crash-proof recovery sagas.
- **Fail-Closed Qualification (`S04`, `P4`):** Missing or stale telemetry forces risk states to stay **`UNKNOWN`**—synthetic documentation, runbooks, or LLM summaries are rejected (`422 SYNTHETIC_FALLBACK_FORBIDDEN`).
- **Path Independence & Sealed Proof (`S07`, `P1`, `P5`):** Verifies failover separation across `9` shared-fate dimensions (`REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, `VENDOR`) and seals assessments as canonical **RFC 8785 SHA-256 + RS256 JWS `DecisionEnvelope`s** with replay tamper detection.
- **Two-Person Control, Graph Delta & 8-Layer Recovery (`S05`, `S10`, `S11`, `P2`, `P3`, `P6`):** No single person approves their own high-risk action (`SELF_APPROVAL_FORBIDDEN`). Right before execution, `S10` checks that blast radius hasn't widened (`P2`), issues a single-use RS256 authorization token (`P3`), and `S11` validates **all 8 layers** (`Infra -> Platform -> App -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe`)—rolling back automatically (`compensate()`) if any layer fails.
- **Safe AI Advisors + Optional Keras 3 & Ray Pipeline (`S08`, `S09`, `ml-trainer`, `P7`):** Customer-facing AI workloads undergo 6 empirical checks (`S04`). Internal Advisory AI agents (`S09`) run behind SSRF/PII firewalls and a permutation-invariant **Dissent Arbiter (`P7`)** that never suppresses blocking Critic warnings. An optional toggle-gated Python **`Keras 3.15+` + `Ray 2.60+` (`Data`, `Tune`, `Train`, `Serve`)** sidecar (`services/ml-trainer`, off by default) can train and serve `SHADOW` anomaly forecasters gated by `S08` Model Cards and automatic drift demotion (`FR-ADP-002`).
- **Practical Sector Profiles, Dual-Approved `Learn → Adapt` & 13-Framework Crosswalks (`S02`, `S08`, `S14`):** Pre-configured baselines (`SectorProfileService`) map **5 critical sectors** (`Financial Services`, `Healthcare`, `Government`, `Telecommunications`, `Energy & Industrial`) to governed-autonomy ceilings (`Levels 0–4`) and **13 regulatory standards** (`ComplianceAssuranceService`), while `AdaptationLifecycleService` closes post-incident learning into dual-approved threshold, runbook, or drill updates.
- **Editorial Web Portal & Product Console (`uacrf-website` & `UX01`):** Includes both the customer-facing Light-theme showcase, `/guide` training & chaos sandbox playbook, plain-English 2-axis readiness check (`uacrf-website/` on `:3000`) and the protected operational portal (`services/experience-ui` on `:8081` behind `EDGE01`).

### End-to-End Closed-Loop & Critical Sector Architecture

![UACRF Closed-Loop Operating Model & Critical Sector Map](docs/assets/uacrf-operating-landscape.svg)

---

## Documentation Hub

| Document Suite | Audience | Start Here |
|---|---|---|
| **Master Table of Contents** | Everyone (Organized Index of All Docs) | [Documentation Index](docs/README.md) |
| **Training Curriculum** | Beginners, Operators, Engineers, Auditors | [Training Overview](docs/training/README.md) |
| **Javadoc & Coding Concepts** | Java & Python Engineers, Reviewers | [Javadoc Workspace Guide](docs/javadoc/README.md) |
| **Platform Reference & Module Map** | Architects, Product & Delivery Leads | [Platform Reference](docs/Platform-reference.md) |
| **Diagrams (Class / Sequence / Activity)** | System & Security Architects | [Class](docs/diagrams/CLASS_DIAGRAMS.md) · [Sequence](docs/diagrams/SEQUENCE_DIAGRAMS.md) · [Activity](docs/diagrams/ACTIVITY_DIAGRAMS.md) |
| **Architecture Specs & ADRs** | Tech Leads & Security Reviewers | [System Overview](docs/architecture/SYSTEM_OVERVIEW.md) · [Tech Approach & CCF](docs/architecture/TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) · [ADR-001](docs/adr/ADR-001-polyglot-authority.md) |
| **External Rollout & Pending Work** | SREs, Cloud Admins, Compliance Leads | [External Rollout Approach](docs/deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md) · [Local & Multi-Cloud Setup](docs/deployment/LOCAL_AND_TARGET_INFRA.md) · [Traceability Matrix](docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) |

---

## Published Research Behind UACRF

Authored by **Oluwafemi O. Fabiyi** and **Michael M. Yeboah**, the peer-reviewed foundation paper models coupled multi-layer risk, bounded recovery authority, and non-authoritative quantitative scoring (`r(t+1)`, `S(t)`, `RCI(t)`, `ER(t)`).

> **Citation:** Fabiyi, O. O., & Yeboah, M. M. (2026). [*UACRF: A Unified Adaptive Framework for Resilient AI-Cloud Systems Supporting Critical Digital Infrastructure*](https://nahdapublications.org/nid/nid/njbei.2026.0001). *NJBEI Review*, 1.0, 1–29. Published September 18, 2026. NID: `nid/njbei.2026.0001`.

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
- **Interactive Chaos Sandbox Workbench (`Standalone` ↔ `Live UACRF :8080`):** `http://127.0.0.1:8490`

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

### 4. Run Automated Chaos Toolkit Suite (`infra/chaos/`)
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

### 6. Run Public Website & Training Guide (`uacrf-website/`, Separate Private Repo)
The commercial website and `/guide` portal live in an independent private repository (`fenoch4real/uacrf-unified-adaptive-cloud-resilience-framework-website`, excluded via `.gitignore`):
```bash
git clone https://github.com/fenoch4real/uacrf-unified-adaptive-cloud-resilience-framework-website.git uacrf-website
cd uacrf-website
npm install
npm run dev
# Visit http://127.0.0.1:3000 and http://127.0.0.1:3000/guide
```

---

## License

Copyright (C) 2026 Oluwafemi O. Fabiyi.  
Licensed under the **GNU Affero General Public License v3.0 (AGPL-3.0)** — see [LICENSE](LICENSE) for full terms.
