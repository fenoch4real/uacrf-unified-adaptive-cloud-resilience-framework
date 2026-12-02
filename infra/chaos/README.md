# UACRF Chaos Toolkit & Multi-Cloud Case Study Simulation Sandbox (`infra/chaos/`)

Executes **10 reproducible Chaos Toolkit (`chaostoolkit`) experiments** proving UACRF's deterministic safety guarantees (`F01`–`F14`, `P1`–`P7`, `OPA` strict fail-closed, `Keycloak` JWT/OIDC enforcement, `ml-trainer` drift auto-demotion) across **4 commerce case studies**:

1. **Northstar Checkout (`northstar`)** — UACRF baseline architecture
2. **AWS Retail Store (`aws-retail`)** — [`aws-containers/retail-store-sample-app`](case-studies/aws-retail-store/README.md)
3. **Google Cloud Online Boutique (`gcp-boutique`)** — [`GoogleCloudPlatform/microservices-demo`](case-studies/gcp-online-boutique/README.md)
4. **Azure AKS Store Demo (`azure-store`)** — [`Azure-Samples/aks-store-demo`](case-studies/azure-aks-store/README.md)

## Quickstart (Local Embedded Simulator)

```bash
cd infra/chaos
python3 -m venv .venv
.venv/bin/pip install -r requirements.txt
.venv/bin/python run_sandbox.py --case-study all
```

View generated results under `infra/chaos/artifacts/`:
- `scorecard.html` (light-theme executive scorecard)
- `scorecard.md`
- `scorecard.json`
- `journals/*.json` (Chaos Toolkit execution journals)

## Running with Toxiproxy + Docker Compose

```bash
docker compose -f infra/chaos/docker-compose.chaos.yml up -d
UACRF_CHAOS_SANDBOX_URL=http://127.0.0.1:8490 \
UACRF_TOXIPROXY_URL=http://127.0.0.1:8474 \
  .venv/bin/python run_sandbox.py --case-study all
```

## Automated Test Suite

```bash
cd infra/chaos && .venv/bin/pytest -v
```
