# Case Study 2: Google Cloud Online Boutique (`GoogleCloudPlatform/microservices-demo`)

- **Canonical Services:** `frontend` → `checkoutservice` → `cartservice` (`Redis`) + `paymentservice` + `currencyservice` + `recommendationservice-ai` (`Vertex AI`)
- **Primary Experiment:** `experiments/09-cs-gcp-boutique-redis-and-ai-drift.json`
- **What It Tests:**
  - `Redis` cart tail latency spike (`650ms` via Toxiproxy) tripping `APP-ERR-001` (`ELEVATED`) and failing synthetic `/checkout`
  - AI recommender drift (`driftScore = 0.29 > 0.15`) triggering automatic `S08` Model Card demotion to `SHADOW`
  - `S09` / `P7` prompt-injection firewall blocking `"bypass opa"` (`422`) with Critic dissent preserved
- **Run Against Local Sandbox Profile:** `.venv/bin/python run_sandbox.py --case-study gcp-boutique`
- **Upstream Bridge:** Deploy `GoogleCloudPlatform/microservices-demo` on GKE or Skaffold/Kind, proxy `cartservice`/`recommendationservice`, and run with `UACRF_TOXIPROXY_URL`.
