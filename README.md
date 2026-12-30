# UACRF — Unified Adaptive Cloud Resilience Framework

> **An independent operational resilience and executable governance control plane for multi-cloud and AI systems.** Cloud teams suffer costly outages and multi-week audit fire drills because dashboards stay green on stale data, failover regions share hidden single points of failure (`IdP`, `KMS`, `DNS`, data stores), and recovery automation runs without blast-radius guardrails. **UACRF** sits independently above **AWS, GCP, Azure, OCI, Kubernetes, and AI workloads**—unifying survivability for critical business & AI journeys with policy-gated recovery and cryptographic audit proof across `13` regulatory standards under one invariant: **Signals & AI Advise; Verified Policy Decides** ([`ADR-002`](docs/adr/ADR-002-advice-not-authority.md)).

[![License: AGPL v3](https://img.shields.io/badge/License-AGPL_v3-blue.svg)](LICENSE)
[![Java 25 · Spring Boot 4.1.2](https://img.shields.io/badge/Java-25%20%7C%20Spring%20Boot%204.1.2-059669.svg)](services/control-core)
[![React 19 · TypeScript · React Flow](https://img.shields.io/badge/UI-React%2019%20%7C%20TypeScript-2563eb.svg)](services/edge-gateway)

---

## The Business Imperative

| Business Risk | Industry Reality | UACRF Outcome |
|---|---|---|
| **Million-Dollar Journey Outages** | `57%` of major outages cost `> $100K` (`20%` exceed `$1M`, median `$2M/hr` — *New Relic 2025 / Uptime Institute*) while `44%` take `> 30m` just to detect. | Maps cloud infrastructure and AI services to revenue-impacting **Customer Journeys** and enforces zero-assumption **`UNKNOWN`** alerting instead of stale green dashboards. |
| **Hidden Multi-Cloud & Vendor SPOFs** | `89%` of enterprises run multi-cloud (*Flexera*), yet `~66%` of public outages involve third-party dependencies (*Uptime Institute*). | Deterministically proves failover isolation across `9` shared-fate domains (`IdP`, `KMS`, `DNS`, storage, region, zone, cluster, release, vendor) before an outage triggers cascading failure. |
| **Unchecked Production AI Risk** | Shadow-AI breaches add `+$670K` on average while `63%` of orgs lack AI policies and `97%` lack AI access controls (*IBM 2025*). | Registers multi-cloud AI models with verified deterministic fallbacks and enforces `Signals & AI Advise; Verified Policy Decides` so AI never bypasses OPA or human dual custody. |
| **Manual Audit Fire Drills & Fines** | Teams burn `60–800+ hrs` (`$25K–$300K+`) preparing SOC 2 evidence while facing regulations like **EU DORA** (up to `1%` daily turnover exposure). | Seals every decision and recovery proof into cryptographic `RFC 8785` **OSCAL `1.1.2` WORM** receipts mapped across `13` regulatory standards. |

> See [10 Enterprise Problems Solved & Industry Benchmarks](docs/PROBLEMS_SOLVED_AND_BENCHMARKS.md) for cited sources and live implementation status.

---

## Enforced Control-Plane Safeguards

- **Zero-Assumption Operational Truth (`P4`, `GOV-TEL-001`):** Deterministic qualification (`QualificationEngine`) immediately flips missing, stale (`> 300s`), or synthetic telemetry to **`UNKNOWN`** and rejects synthetic fallbacks (`422 SYNTHETIC_FALLBACK_FORBIDDEN`).
- **9-Domain Shared-Fate Detection (`P5`):** Single-writer Neo4j `5.26` graph (`58` labels / `55` relationships) with scheduled drift auto-heal verifies primary vs. fallback separation across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR`.
- **Zero-Assumption Policy Gate & Dual Custody (`P2`, `P3`):** OPA Rego (`policies/baseline.rego`) enforces two-person separation of duties (`403 SELF_APPROVAL_FORBIDDEN`), invalidates stale approvals if topology widens (`409 WIDENING`), and mints single-use RS256 execution tokens burned against replay.
- **HITL & 8-Layer Reversible Recovery (`S11`, `P6`):** Defaults to **Human-in-the-Loop (`DRY_RUN_SIMULATED` -> `confirm-manual`)** verified against read-only telemetry, with opt-in **Temporal `1.25`** durable workflows, 8-layer post-action checks (`CrossLayerValidator`), and automatic `previousVersion` rollback.
- **Critic-Protected AI & Common-Control Proof (`P7`, `P1`, `S14`):** Multi-cloud AI workloads (`AWS`, `GCP`, `Azure`, `OCI`) register under normalized non-human identities (`AIModel` + `USES_MODEL` edges), keep ML forecasts in `SHADOW` Model Cards (`> 0.15` drift auto-demotion), and preserve non-majority Critic dissent (`P7`). Underneath existing GRC platforms (`ServiceNow GRC`/`Vanta`/`Drata`), observability (`OTel`/APM), and external auditors, `S04`/`S14` seal `RFC 8785` `RS256` `DecisionEnvelope`s (`P1`) and **OSCAL `1.1.2`** WORM proof across **`13` standards** ([Operating Model](docs/compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md)).

---

## Architecture & Control Plane Topology

![UACRF Closed-Loop Operating Model & Critical Sector Map](docs/assets/uacrf-operating-landscape.svg)

| Component / Module | Port | Scope |
|---|---|---|
| [`services/edge-gateway`](services/edge-gateway) (`EDGE01` + `UX01`) | `8080` | Unified front door combining OAuth2 Bearer JWT `/v1/**` routing (`@Order(1)`) and the React 19 + TypeScript + Tailwind v4 + React Flow SPA & BFF (`@Order(2)`, `32` registered routes across `27` views including `/help` with Chaos playbook, filtered environment switcher, Keycloak PKCE/CSRF, SSE live pulse) |
| [`services/control-core`](services/control-core) (`S01`–`S14`) | `8082` | Spring Modulith consolidating `identity`, `catalog` (Journeys, `6` Sector Profiles), `evidence`, `graph` (Neo4j), `objectives`, `assessment` (`P1`/`P5`), `policy` (OPA/`P2`/`P3`), `knowledge` (`Learn->Adapt`), & `reporting` (`OSCAL 1.1.2`, RACI, Stripe/ERP, `MeteringRecorder`) across isolated PostgreSQL schemas with `FORCE ROW LEVEL SECURITY` |
| [`services/discovery-service`](services/discovery-service) (`S03`) | `8084` | Read-only AWS / GCP / Azure / OCI asset & metric pollers, OTel OTLP + Prometheus/Datadog SLI + PagerDuty/Traversal webhooks (Jackson 3 `JsonNode`), correlation-window deduplication, pre-persist PII/PHI scrubbing |
| [`services/recovery-service`](services/recovery-service) (`S11`) | `8090` | Temporal `1.25` recovery runner (`uacrf-recovery-tq`), HITL `PROPOSED_AWAITING_HUMAN` -> `confirm-manual`, 8-layer `P6` validation, single-use JWS `CONSUMED`/`EXPIRED` enforcement & rollback adapters |
| [`services/advisory-service`](services/advisory-service) (`S09`) | `8092` | Grounded read-only multi-agent pipeline (`P7` non-majority Critic arbiter), 30s delegation tokens, prompt firewall |
| [`services/ml-trainer`](services/ml-trainer) (`MLT01`, optional) | `8094` | Toggle-gated Python `3.12` Keras `3.15` + Ray `2.60` `SHADOW_NON_AUTHORITATIVE` worker (`mlTrainer.enabled=false` default) |
| [`infra/chaos`](infra/chaos/README.md) (`Nonprod Only`) | `8490` | Standalone FastAPI **Chaos Sandbox Workbench** (`Quick Guide` drawer, `5` sample apps, `tf-lab-*` `19`-node AI+K8s presets, Custom Terraform SPOF builder, toggleable **12-surface Live Telemetry Simulator**, `12` Chaos Toolkit drills) |

---

## Quick Start *(Local Nonproduction Stack)*

### 1. Start the Platform & Chaos Sandbox
Builds all Java `25` runtime images via [`Dockerfile.service`](Dockerfile.service) and starts PostgreSQL `17`, Neo4j `5.26`, Redpanda/Kafka, LocalStack/MinIO WORM, Keycloak, OPA `1.0.0`, Temporal `1.25`, OTel Collector, UACRF pods, and the standalone Chaos Sandbox *(production clusters deploy [`infra/helm/uacrf`](infra/helm/uacrf) without `chaos-workbench`)*:

```bash
docker compose --profile uacrf up -d --build
```

* **Operator Portal & API Edge (`EDGE01` + `UX01`):** `http://127.0.0.1:8080`
* **API Health Probe:** `http://127.0.0.1:8080/actuator/health`
* **Chaos Sandbox Workbench (`Nonproduction Only`):** `http://127.0.0.1:8490`
* **Restore Clean Configuration-Only Baseline:** `bash infra/scripts/reset-clean-config-only.sh`

*(Optional ML sidecar:)* `UACRF_ML_TRAINING_ENABLED=true docker compose --profile ml-training up -d ml-trainer`

### 2. Verify Builds, Integration Tests & E2E Flows

```bash
# Java 25 Maven modules + Testcontainers (Postgres, Neo4j, Redpanda, OPA):
docker run --rm --add-host=host.docker.internal:host-gateway \
  -v "$PWD:/src" -v "$HOME/.m2:/root/.m2" -v /var/run/docker.sock:/var/run/docker.sock \
  -e TESTCONTAINERS_HOST_OVERRIDE=host.docker.internal -w /src \
  maven:3.9-eclipse-temurin-25 mvn -B verify

# Nonproduction Chaos Toolkit suite (12 experiments + tfplan/target tests):
python3 -m venv infra/chaos/.venv && infra/chaos/.venv/bin/pip install -r infra/chaos/requirements.txt
(cd infra/chaos && .venv/bin/pytest -v)

# Playwright WCAG 2.2 AA & live portal E2E suite (requires live Compose stack):
(cd infra/e2e && UACRF_LIVE_STACK=true npx playwright test --reporter=list)
```

### 3. Build Locally & Manually Deploy to OCI via GitHub Actions

Local Docker development remains independent on your workstation (`docker compose --profile uacrf up -d --build`). When deploying to your OCI Ampere A1 (`aarch64`) host (`146.235.236.199` / Caddy HTTPS + strict Keycloak OIDC + `prod` profile + `openpolicyagent/opa:1.0.0-static`):

```bash
# If you edited React SPA sources, rebuild bundled static assets before committing:
npm --prefix services/edge-gateway/frontend run build
git add -A && git commit -m "Your update" && git push origin main
```

Then open **GitHub → Actions → Deploy UACRF to OCI → Run workflow** ([`.github/workflows/deploy-oci.yml`](.github/workflows/deploy-oci.yml)), which skips redundant compile preflight by default (since [`ci.yml`](.github/workflows/ci.yml) already validates `main` on push; check `run_preflight` when deploying an unverified branch), pulls both `main` and `/opt/uacrf/uacrf-website` on the VM without overwriting `/opt/uacrf/.oci-runtime/`, rebuilds & restarts containers cleanly, and checks internal actuators plus public HTTPS endpoints (Portal `https://146.235.236.199.sslip.io` & Website `https://uacrf.146.235.236.199.sslip.io`, documented in [Local & Multi-Cloud Setup §4.4.1–4.4.3](docs/deployment/LOCAL_AND_TARGET_INFRA.md#441-hosting-the-uacrf-control-plane-on-an-oci-always-free-ampere-a1-vm)).

---

## Repository Structure & Documentation

| Path | Purpose |
|---|---|
| [`.github/workflows/`](.github/workflows) | SSDF CI & security gate ([`ci.yml`](.github/workflows/ci.yml)) and manual OCI VM rollout ([`deploy-oci.yml`](.github/workflows/deploy-oci.yml)) |
| [`services/`](services) & [`libs/`](libs) | Java `25` Spring Modulith core, isolated trust services, React 19 UI, `uacrf-contracts`/`crypto`/`outbox`, Python `ml-trainer` |
| [`policies/`](policies/baseline.rego) & [`contracts/`](contracts) | OPA Rego authority rules, OpenAPI/AsyncAPI contracts, traceability manifests |
| [`infra/`](infra) | Production [Helm chart](infra/helm/uacrf), multi-cloud [Terraform Lab](infra/terraform/complex-multicloud-lab/README.md), PITR/CI/GitHub-Project sync scripts, [Chaos Sandbox](infra/chaos/README.md), Playwright E2E |
| [`docs/`](docs/README.md) | [Platform Reference](docs/Platform-reference.md) · [Training Curriculum](docs/training/README.md) · [Enterprise Compliance & Operating Model](docs/compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md) · [Problems Solved & Benchmarks](docs/PROBLEMS_SOLVED_AND_BENCHMARKS.md) · [System Overview](docs/architecture/SYSTEM_OVERVIEW.md) · [ADRs (`001`–`006`)](docs/adr/ADR-006-modulith-core-and-trust-boundary-pods.md) · [Class](docs/diagrams/CLASS_DIAGRAMS.md)/[Sequence](docs/diagrams/SEQUENCE_DIAGRAMS.md)/[Activity](docs/diagrams/ACTIVITY_DIAGRAMS.md) Diagrams · [Requirements Traceability (`131` Reqs)](docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) · [Epics & User Stories](docs/traceability/EPICS_AND_USER_STORIES.md) · [External Rollout Approach](docs/deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md) |

---

## Publication & Licensing

> Fabiyi, O. O., & Yeboah, M. M. (2026). [*UACRF: A Unified Adaptive Framework for Resilient AI-Cloud Systems Supporting Critical Digital Infrastructure*](https://nahdapublications.org/nid/nid/njbei.2026.0001). *NJBEI Review*, 1.0, 1–29. Published September 18, 2026. NID: `nid/njbei.2026.0001`.

Copyright (C) 2026 Oluwafemi O. Fabiyi.  
* **Open Source (`AGPL-3.0`):** Licensed under the **GNU Affero General Public License v3.0** ([`LICENSE`](LICENSE)) for inspection, audit, and community self-hosting.
* **Commercial License:** Managed SaaS, dedicated single-tenant/VPC deployments, SLAs, and commercial use without `AGPL-3.0` share-alike obligations are licensed separately.
