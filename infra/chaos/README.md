# UACRF Chaos Toolkit & Multi-Cloud Case Study Simulation Sandbox (`infra/chaos/`)

Executes **12 reproducible Chaos Toolkit (`chaostoolkit`) experiments** and provides an **Interactive Visual Workbench** (`http://127.0.0.1:8490/`, **strictly Nonproduction / Staging only**) proving UACRF's deterministic safety guarantees (`F01`–`F14`, `P1`–`P7`, `OPA` zero-assumption gating, `Keycloak` JWT/OIDC enforcement, `ml-trainer` drift auto-demotion) across **5 cloud reference case studies** plus live connected `/services`:

1. **Northstar Checkout (`northstar`)** — UACRF baseline architecture
2. **AWS Retail Store (`aws-retail`)** — [`aws-containers/retail-store-sample-app`](case-studies/aws-retail-store/README.md)
3. **Google Cloud Online Boutique (`gcp-boutique`)** — [`GoogleCloudPlatform/microservices-demo`](case-studies/gcp-online-boutique/README.md)
4. **Azure AKS Store Demo (`azure-store`)** — [`Azure-Samples/aks-store-demo`](case-studies/azure-aks-store/README.md)
5. **OCI Enterprise Cloud Native (`oci-cloud`)** — Oracle Cloud Infrastructure (`OKE`, `Autonomous DB`, `OCI Vault KMS`)

## Quickstart 1 · Interactive Visual Workbench (`Standalone` ↔ `Live UACRF`)

Launch the FastAPI workbench locally (`standalone` by default, or pass `UACRF_CHAOS_MODE=auto` / `live` to target `http://127.0.0.1:8080`):

```bash
cd infra/chaos
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/uvicorn uacrf_chaos.target_server:app --host 127.0.0.1 --port 8490
```

Open **`http://127.0.0.1:8490/`** (**Nonproduction / Staging Sandbox Only**, or launch directly from UACRF `/setup` and `/experiments` via **Open Chaos Sandbox (:8490)** which pre-binds your active `tenantId` & `environmentId`) to:
- Switch cleanly between **Standalone State** (zero-dependency Python simulator) and **Live UACRF Instance** (`edge-gateway :8080`, `Nonproduction Lab` or custom sandbox `Workspace ID` — `Production` targeting is explicitly blocked on `:8490`).
- **1 · Sample Application Profiles & 2 · Terraform Multi-Cloud Lab Presets (`tf-lab-*`):** Pick any of the 5 sample apps (`Northstar`, `AWS`, `GCP`, `Azure`, `OCI`) or 5 Terraform presets (`tf-lab-all` 19-node 4-cloud mesh with normalized AI agents, `tf-lab-aws`, `tf-lab-gcp`, `tf-lab-azure`, `tf-lab-oci`). In **Live UACRF Instance** mode, selecting a profile or clicking **Push Config → UACRF** automatically provisions read-only connectors, services/AI workloads (`/v1/agent-workloads`), normalized AI dependency proofs (`/v1/evidence/ai-dependencies`), `SHADOW` ML Model Cards (`/v1/models`), Checkout journey + steps + dual-approved Business Impact Profile, canonical Neo4j edges (`USES_MODEL`), S05 control evaluations, and P4/P5 path certifications directly into UACRF.
- **Custom Terraform & Shared-Fate SPOF Builder (`/admin/custom-terraform`):** Toggle `AWS`, `GCP`, `Azure`, `OCI`, `Include K8s & DB Stores`, `Shared KMS SPOF`, `Shared IdP SPOF`, `Shared DNS SPOF`, and `Initial SLI %`, then click **Apply & Push Terraform Config** to watch `/dependencies` (100% auto-fitted canvas), `/control` (`NORMAL` / `ELEVATED` / `CRITICAL`), and `/assess` (`Not Independent` ↔ `Certified`) update live in UACRF (`:8080`). Use **Purge UACRF Workspace** (`POST /admin/purge-uacrf`) to reset cleanly.
- **Live Production Telemetry Stream Simulator (`telemetry_sim.py`, `/admin/telemetry-sim`, `/admin/telemetry-sim/tick`):** Toggle continuous background ticks (`5s`–`30s`) or **Emit 1 Tick Now** across **all 12 UACRF ingestion & evaluation surfaces** (**AWS CloudWatch**, **GCP Cloud Monitoring**, **Azure Monitor**, **OCI Monitoring**, **Cloud Inventory** `/v1/inventory/normalize`, **Correlation Dedup** `/v1/telemetry/correlate-batch`, **OpenTelemetry OTLP** `/v1/telemetry/otel` metrics/logs/spans + runtime edges, **Prometheus SLI** `/v1/telemetry/import/prometheus`, **Datadog Series** `/v1/telemetry/import/datadog`, **PagerDuty v3** `/v1/telemetry/webhooks/pagerduty`, **Traversal AI-SRE** `/v1/telemetry/webhooks/traversal`, and full-fleet **S05 Control** sweeps `/v1/control/evaluate` across up to `24` discovered targets per tick). Dynamically discovers up to `24` configured services, data stores, and AI agents in the active nonproduction workspace (`NONPROD_ONLY_GUARD` rejects `PRODUCTION` workspaces with HTTP `400`), supports 4 waveform scenarios (`diurnal_healthy`, `brownout_saturation`, `traffic_surge`, `ai_drift_anomaly`) plus `STAGING_SURFACE_MIRROR` vs. `CHAOS_SIMULATED_TAGGED` provenance, syncs drift > `0.15` to `DEMOTED TO SHADOW`, pauses cleanly (`BLACKOUT_PAUSED`) under `Telemetry Blackout` or `Collector Auth Expired`, and resets cleanly back to `diurnal_healthy` on **Reset Healthy** (while passive `workbench-state` polling checks `/v1/policy/status` read-only without emitting spurious proposals).
- **3 · One-Click Fault Drills, Sliders & Security Probes:** Run 11 fault drills across **DNS (`DNS Resolution Fail`)**, **Network (`Packet Loss / Partition`)**, **Infrastructure / Containers (`Pod Eviction & CPU Saturation`)**, **Cloud Connectivity (`Connector Auth Expired`, `Multi-Cloud Blindspot`)**, **Governance (`OPA`, `P2`, `P5`, `P6`, `AI Drift`)**, plus Spoofed Auth (`DEV_MODE_OIDC_DISABLED` when local OIDC is off, `401`/`403` when `OIDC_ENABLED=true`), Prompt Injection (`422`), and 3-Role Coordinated Agent probes. Operational drills (`Telemetry Blackout`, `Connector Auth Expired`, `DNS + Cross-AZ`, `Pod Eviction`, `OPA Gate Outage`, `Post-Recovery Probe Failure`) preserve any active Terraform/custom workspace topology, and `OPA Gate Outage` / `Post-Recovery Probe Failure` mirror Live fail-closed and P6 auto-compensation verdicts across both **Standalone** and **Live UACRF** modes.
- **Built-In `Quick Guide` Drawer (`#chaosHelpDrawer`):** Open **Quick Guide** in the `:8490` topbar anytime for a 5-step operator walkthrough, `Standalone` vs. `Live` comparison, and direct link to UACRF's full portal playbook (`http://127.0.0.1:8080/help`).
- **Strict Separation from UACRF (`:8080`):** All sample apps, Terraform demo presets, custom SPOF builders, fault toggles, latency/drift sliders, telemetry waveforms, and red-team probes stay isolated in Chaos Sandbox (`:8490`) so UACRF (`/setup`, `/control`, `/experiments`) contains zero demo/test fixtures.

## Quickstart 2 · Run All 12 Chaos Toolkit Experiments (CLI & Scorecard)

```bash
cd infra/chaos
.venv/bin/python run_sandbox.py --case-study all
```

View generated results under `infra/chaos/artifacts/`:
- `scorecard.html` (light-theme executive scorecard)
- `scorecard.md`
- `scorecard.json`
- `journals/*.json` (Chaos Toolkit execution journals)

## Running with Full UACRF Stack (`--profile uacrf`) or Toxiproxy

```bash
# Recommended (local / non-prod evaluation): boot the UACRF stack (control-core + isolated pods) + Chaos Workbench (:8490 in Live mode)
docker compose --profile uacrf up -d --build

# Or run the isolated Toxiproxy + Python Target harness:
docker compose -f infra/chaos/docker-compose.chaos.yml up -d
UACRF_CHAOS_SANDBOX_URL=http://127.0.0.1:8490 \
UACRF_TOXIPROXY_URL=http://127.0.0.1:8474 \
  .venv/bin/python infra/chaos/run_sandbox.py --case-study all
# Optional: install Kubernetes & cloud provider Chaos Toolkit drivers for nonproduction cluster testing
.venv/bin/pip install -e ".[infra]"
```

## Automated Test Suite

```bash
cd infra/chaos && .venv/bin/pytest -v
```
