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

Open **`http://127.0.0.1:8490/`** (**Nonproduction / Staging Sandbox Only**) to:
- Switch cleanly between **Standalone State** (zero-dependency Python simulator) and **Live UACRF Instance** (`edge-gateway :8080`, `Nonproduction Lab` — `Production` targeting is explicitly blocked on `:8490`).
- Pick any of the 5 cloud case studies (`Northstar`, `AWS`, `GCP`, `Azure`, `OCI`), run 11 one-click fault drills across **DNS (`DNS Resolution Fail`)**, **Network (`Packet Loss / Partition`)**, **Infrastructure / Containers (`Pod Eviction & CPU Saturation`)**, **Cloud Connectivity (`Connector Auth Expired`, `Multi-Cloud Blindspot`)**, and **Governance (`OPA`, `P2`, `P5`, `P6`, `AI Drift`)**, or test Spoofed Auth and Prompt Injection blocks.
- In **Live UACRF Instance** mode, the **Live Cloud Connections & External Service Override** panel syncs real connectors (`/v1/connections`) and non-simulator discovered services (`/v1/services`), letting you override drills onto any real external service while fault drills submit real evaluations, policy proposals, failover path certifications, and advisory findings into UACRF (`/control`, `/control/approvals`, and `/advisory`).
- **Separation from Operator Portal (`/control` & `/experiments`):** Instant fault toggles, DNS/network/container drills, latency/drift sliders, and red-team security probes stay isolated inside the Chaos Workbench (`:8490`, nonproduction only) so `/control` remains strictly zero-assumption and `/experiments` manages approval-gated Production/Staging resilience tests (`<= 25%` blast-radius cap).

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
