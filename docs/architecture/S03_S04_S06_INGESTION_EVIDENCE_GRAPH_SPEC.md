# S03, S04, and S06 Ingestion, Evidence & Knowledge Graph Specification

> **Purpose:** Convert raw multi-cloud and OpenTelemetry signals (`GCP`, `AWS`, `Azure`, `OCI`, `Kubernetes`, `OTel`) into PII-scrubbed, WORM-locked qualified evidence and a tamper-checked Neo4j dependency graph while preserving strict authority boundaries.

---

## Service Snapshot

| Service | Module | Port | Owned Stores | Exclusive Write Authority |
|---|---|---|---|---|
| **S03** Discovery & Telemetry Adapter | `services/discovery-service` | `8084` | `uacrf_discovery` | Connector health, PII-scrubbed observations, discovered edges |
| **S04** Evidence Qualification & Storage | `services/control-core` (`evidence` module) | `8082` | `uacrf_core` (`evidence` schema) + S3 Object Lock | Qualification verdicts, WORM object blobs, package readiness, AI checks |
| **S06** Knowledge Graph Projection & Query | `services/control-core` (`graph` module) | `8082` | `uacrf_core` (`graph` schema) + **Neo4j 5.26** | Sole Neo4j writer, `58`-label / `55`-relationship enforcement, drift detection |

---

## Core Requirements & Invariants

1. **Multi-Cloud Discovery SPI, Live Pollers, IAM Verify & OTel/SLI Importers (`S03`):**
   - Cloud collectors (`MultiCloudTelemetryAdapters.*`: AWS, GCP, Azure, OCI, OTel) implement `TelemetryAdapter`.
   - `CloudInventoryPollerGateway` and per-cloud credential/telemetry pollers (`{Gcp,Aws,Azure,Oci}CredentialProvider` + `*RuntimeTelemetryPoller`) execute signed REST inventory and runtime metric/log polling across GCP, AWS (native SigV4), Azure (Entra OAuth2), and OCI (Request Signature v1), plus live **Verify IAM Boundary** (`POST /v1/connections/{connectionId}/verify` -> `VERIFIED_READ_ONLY`) and unregistered **Discovered Service Candidates** (`GET /v1/discovery/service-candidates`) for promotion into `S02`.
   - `ContinuousTelemetryStreamService` (`/v1/telemetry/stream-policy*`, `POST /v1/telemetry/otel/**`), `CorrelationWindowService` (`/v1/telemetry/correlate-batch`, `/v1/telemetry/correlation-stats`), and `ObservabilityAndIncidentService` (`/v1/telemetry/import/prometheus`, `/v1/telemetry/import/datadog`, `/v1/telemetry/webhooks/pagerduty`, `/v1/telemetry/webhooks/traversal`) handle continuous OTLP JSON streaming, multi-layer correlation, and Day-1 APM/incident imports.
   - Local lab simulations live exclusively in `SampleLocalScenarioGenerator` tagged `SAMPLE_LOCAL` / `SAMPLE_ONLY`.

2. **Pre-Storage PII/PHI Sanitization (`S03`):** `PiiPhiScrubber` redacts email addresses, SSNs, PCI card numbers, Bearer tokens, and cloud access keys before observations enter PostgreSQL or the outbox bus.

3. **No-Synthetic-Fallback & WORM Storage (`S04`):** `QualificationEngine` enforces freshness TTLs and graph-revision bindings, locks qualified payloads into S3 Object Lock (`ObjectLockWormClient`), and rejects `KNOWLEDGE_DOC`, `ADVISORY_DRAFT`, `LLM_SUMMARY`, or `RUNBOOK` evidence with `422 SYNTHETIC_FALLBACK_FORBIDDEN`. Missing probes keep readiness explicitly `UNKNOWN`.

4. **Customer AI Empirical Checks (`S04`):** Protected AI dependencies require 6 verified checks: `endpoint_availability`, `latency_p95`, `model_quality`, `subgroup_safety`, `feature_freshness`, and `fallback_capacity`.

5. **Sole Neo4j Writer, Non-Causation & Drift Detection (`S06`):** All graph mutations validate `58` node labels, `55` relationship types, and prohibited property keys (`Neo4jOntology`). `UNCERTAIN` edges display dashed with non-causation notices, and `GraphDriftReconciler` compares Neo4j projections against sealed PostgreSQL revisions (`PROJECTED` vs. `DRIFTED`). When non-production sandbox reset (`uacrf.sandbox.flush-enabled=true`) runs for a non-production `environmentId`, `Neo4jGraphGateway.flushEnvironmentSubgraph(...)` detaches and deletes only matching `(tenantId, environmentId)` Neo4j nodes via `SandboxEnvironmentResetHook` while preserving strict single-writer isolation.

6. **Live Environment Safety Guard (`SANDBOX` vs. `LIVE`):** `UX01` refuses loading `SAMPLE_LOCAL` test fixtures into any `PRODUCTION` or `REGULATED` environment so sample telemetry never mixes with real enterprise evidence or `WORM` (`evidence.object_blob`) vaults.
