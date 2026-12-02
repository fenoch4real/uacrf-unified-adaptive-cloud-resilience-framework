# Case Study 1: AWS Retail Store Sample App (`aws-containers/retail-store-sample-app`)

- **Canonical Services:** `retail-ui` → `checkout` → `orders` (`RDS Postgres`) + `carts` (`DynamoDB`) + `rabbitmq` + `catalog` (`MySQL`)
- **Primary Experiment:** `experiments/08-cs-aws-retail-rds-and-mq-backpressure.json`
- **What It Tests:**
  - `RDS` connection pool / latency degradation and `RabbitMQ` queue backpressure (`PLT-QUE-001` / `DAT-DB-001` $\to$ `CRITICAL`)
  - `P5` detection of shared `KMS_KEY` & single-AZ coupling across failover paths (`NOT_INDEPENDENT`)
  - `P6` post-recovery synthetic `/checkout` probe gating automatic rollback
- **Run Against Local Sandbox Profile:** `.venv/bin/python run_sandbox.py --case-study aws-retail`
- **Upstream Bridge:** Deploy upstream `aws-containers/retail-store-sample-app` in EKS or Kind, route `orders`/`rabbitmq` through Toxiproxy (`:8474`), and configure `UACRF_CHAOS_SANDBOX_URL` + `UACRF_EDGE_URL`.
