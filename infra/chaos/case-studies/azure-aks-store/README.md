# Case Study 3: Azure AKS Store Demo (`Azure-Samples/aks-store-demo`)

- **Canonical Services:** `store-front` → `order-service` → `makeline-service` (`Cosmos DB`) + `azure-service-bus` + `product-service` (`Azure OpenAI`)
- **Primary Experiment:** `experiments/10-cs-azure-aks-cosmos-throttle-and-p2-delta.json`
- **What It Tests:**
  - `Cosmos DB` `429` RU throttling & `Service Bus` stall degrading order capture (`CRITICAL` + checkout `503`)
  - Mid-approval Neo4j topology fan-out widening triggering **`P2` `409 MATERIAL_GRAPH_DELTA_INVALIDATED`** before recovery authorization issuance
  - Separation of single-tenant Entra IdP & single-write-region Cosmos DB failure domains (`P5`)
- **Run Against Local Sandbox Profile:** `.venv/bin/python run_sandbox.py --case-study azure-store`
- **Upstream Bridge:** Deploy `Azure-Samples/aks-store-demo` on AKS or Docker Compose, configure `S03` Azure Monitor/Resource Graph ingestion, and route Service Bus/Cosmos traffic behind Toxiproxy.
