# Module 5 — Expert Mastery: Production Helm, Rego, Multi-Cloud & Incident Playbooks

> **Navigation:** [Syllabus](README.md) · [<- Module 4: AI Safety, Assurance & Lab](04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md) · **Module 5: Expert Mastery** *(Final Module)*
>
> **Level:** `Level 4–5 — Principal SRE, Security Architect & Production Lead` · **Time:** `60 minutes` · **Prerequisites:** [Modules 01–04](README.md)

> **Goal:** Move beyond local `--profile uacrf` experiments into **production hardening, Kubernetes Helm + Istio zero-trust networking, custom OPA Rego safety authoring, PostgreSQL `FORCE RLS` & pool sizing, multi-cloud credential internals, PITR + k6 certification drills, live incident triage, and an Expert Architecture Capstone.**

---

## 1. Local Workbench vs. Production Helm Deployment (`infra/helm/uacrf/`)

Notice carefully what changes when promoting UACRF from local evaluation (`docker compose --profile uacrf`) into an enterprise Kubernetes cluster using [`infra/helm/uacrf/`](../../infra/helm/uacrf/):

| Dimension | Local Workbench (`docker-compose.yml`) | Enterprise Production (`infra/helm/uacrf/values.yaml`) |
|---|---|---|
| **Chaos Workbench (`:8490`)** | Included under `--profile uacrf` for testing | **Never deployed** in production Helm templates |
| **Pod Identity & Filesystem** | Local root/user defaults for dev ergonomics | `runAsNonRoot: true`, `runAsUser: 65532`, `readOnlyRootFilesystem: true`, `allowPrivilegeEscalation: false`, `capabilities.drop: ["ALL"]`, `RuntimeDefault` seccomp (`services.yaml`) |
| **Network Segmentation** | Shared Docker Compose bridge network | `NetworkPolicy` `uacrf-default-deny-ingress` + Istio `PeerAuthentication` `mtls.mode: STRICT` (`security-policies.yaml`) |
| **Auth / Edge / UX** | Keycloak `:8180` dev realm | `oauth2.jwtEnabled: true`, `oauth2.uxOidcEnabled: true`, secret-mounted `UACRF_OIDC_CLIENT_SECRET`, FIPS mode (`fipsEnabled: true`) |
| **Policy Engine (`OPA`)** | Local `./policies` bind-mounted into `:8181` | `opa.enabled: true`, `opa.strictFailClosed: true`, pinned `opa/authz-bundle.tar.gz` (`bundleVersion: "baseline-1.0.0"`), decision logs on |
| **Sandbox Reset Toggle (`Flush`)** | Enabled in Compose (`UACRF_SANDBOX_FLUSH_ENABLED=true`, strictly blocked on `PRODUCTION`) | **Hard-disabled (`global.sandboxFlushEnabled: false`)** in Kubernetes pods; `/v1/internal/sandbox/flush` and `/setup` flush actions remain unreachable in prod |
| **ML Sidecar (`mlTrainer`)** | Toggle-gated via `--profile ml-training` | Disabled by default (`mlTrainer.enabled: false`), requires `requireLiveDataset: true` reading `telemetry.verified_feature_window` |

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}}}%%
flowchart LR
    Caller["Authenticated Operator\nOIDC PKCE / Bearer JWT"] -->|"HTTPS / TLS"| Edge["edge-gateway (:8080)\nEDGE01 API + UX01 Portal"]
    Edge -->|"Istio STRICT mTLS +\n30s S01 Delegation JWT"| Mesh["Replicated Services (replicas >= 2)\ncontrol-core + 3 Trust Pods"]
    Mesh -->|"Zero-Assumption\n(:8181)"| OPA["OPA 1.0.0\nbaseline.rego"]
    Mesh -->|"FORCE RLS +\napp.tenant_id"| PG["PostgreSQL 17\n+ PITR WAL Archive"]
    Mesh -->|"S06 Only"| Neo["Neo4j 5.26\nOntology Guard"]

    classDef safeStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Edge,OPA safeStyle;
    class Caller,Mesh triggerStyle;
    class PG,Neo storageStyle;
```

---

## 2. Authoring & Auditing Custom OPA Policies ([`policies/baseline.rego`](../../policies/baseline.rego))

In production, UACRF refuses any speculative change whenever `opa.strictFailClosed` is enabled and OPA cannot validate `input`. Understanding exact Rego rule precedence is essential before editing custom bundles:

```rego
package uacrf.authz

default decision := {
  "outcome": "DENY",
  "reasons": ["DEFAULT_FAIL_CLOSED"],
  "policyVersion": "baseline-1.0.0"
}
```

### Exact Precedence Rules in `baseline.rego`
1. **Hard Blast-Radius & Reversibility Ceiling:**
   - Computes `effective_max_blast_radius := min([input.policy.maxBlastRadius, input.policy.sectorMaxBlastRadius])` when a valid numeric sector ceiling is supplied (`Healthcare = 2`, `Finance = 3`, etc.).
   - If `input.action.reversible != true` OR `input.action.blastRadius > effective_max_blast_radius` -> **`DENY`** (`BLAST_RADIUS_OR_IRREVERSIBILITY_EXCEEDED`).
2. **Evidence Qualification Gate (`NO-SYNTHETIC-FALLBACK`):**
   - If blast/reversibility passes *but* `input.evidenceQualification != "QUALIFIED"` -> **`RECOMMEND`** (`EVIDENCE_PROVISIONAL_OR_UNKNOWN`). Operators see guidance, zero automated execution.
3. **Human Custody Triggers (`APPROVAL_REQUIRED`):**
   - When evidence is `QUALIFIED`, UACRF mandates **`APPROVAL_REQUIRED`** (`PRODUCTION_OR_CRITICAL_REQUIRES_DISTINCT_APPROVAL`) if **any** of four conditions holds:
     - `input.environment == "production"`
     - `input.graphReconciliationStatus != "COMPLETE"` (e.g., still reconciling or `DRIFTED`)
     - `input.runbook.certified != true`
     - `input.policy.requireDistinctApproval == true`
4. **Bounded Preauthorization (`PREAUTHORIZED`):**
   - Granted **only** when blast limits hold, evidence is `QUALIFIED`, and **none** of the `needs_distinct_approval` triggers fire (i.e., non-production, certified reversible runbook, reconciled graph).

> [!CAUTION]
> **Audit Rule:** Whenever updating `baseline.rego` for an organization, increment `policy_version` and confirm `GET /v1/policy/status` logs the updated `policyVersion` alongside `decision_input_digest` (`SHA-256`) so replay audits can trace which exact Rego bundle governed an incident.

---

## 3. Multi-Cloud Read-Only Credential Internals (`S03` vs `S11`)

Per [`docs/deployment/LOCAL_AND_TARGET_INFRA.md`](../deployment/LOCAL_AND_TARGET_INFRA.md), you do **not** install UACRF inside target cloud accounts to scan them—`S03` polls read-only from outside via short-lived OIDC/signed assertions, strictly separated from `S11` recovery credentials (`NFR-SEC-003`):

| Cloud | `S03` Discovery Signer & Endpoints | Recommended Production Identity Model |
|---|---|---|
| **GCP** | `GcpCredentialProvider` -> `cloudasset.googleapis.com/v1`, `monitoring.googleapis.com/v3`, `logging.googleapis.com/v2` | Service Account with strictly `roles/cloudasset.viewer`, `roles/monitoring.viewer`, `roles/logging.viewer`, `roles/browser` (prefer Workload Identity / short-lived ADC) |
| **AWS** | `AwsSigV4SignerSupport` (`AWS4-HMAC-SHA256`) -> `resource-explorer-2`, `monitoring`, `logs` | Cross-account read-only IAM Role via STS `AssumeRole` + `ExternalId` |
| **Azure** | `AzureCredentialProvider` (Entra ID `client_credentials`) -> `management.azure.com` Resource Graph + Insights + Activity Logs | Read-only Managed Identity / Entra App (`Reader`, `Monitoring Reader`) |
| **OCI** | `OciRequestSignerSupport` (`Signature version="1"` RSA-SHA256) -> `query`, `telemetry`, `audit` | OCI Dynamic Group / API Signing key with read-only inspect policies |
| **OTel** | `OtelReceiverAdapter` -> `:4317` / `:4318` | Mutual-TLS OTLP collectors behind private interconnects (`PrivateLink`, `Cloud Interconnect`, `ExpressRoute`, `Service Gateway`) |

> **Hands-On Multi-Cloud Testbed:** To provision real multi-region infrastructure (with intentional `KMS_KEY`, `IDP`, and `DNS` SPOF traps) inside your own cloud accounts and wire it live into `S03`/`S06`/`S07`, run `./run-lab.sh` inside [`infra/terraform/complex-multicloud-lab/`](../../infra/terraform/complex-multicloud-lab/README.md).

---

## 4. Database Engineering: `FORCE RLS`, Flyway & Connection Pool Math

### Why `postgres` Requires `max_connections=300` (and Production Pool Sizing)
With `control-core` (hosting 9 domain Flyway schemas) plus `4` focused Java pods (`discovery-service`, `recovery-service`, `advisory-service`, and unified `edge-gateway` [`EDGE01` + `UX01`]), Temporal (`temporal-postgres`), and Keycloak booting concurrently, each schema pool + Flyway check consumes connections. Leaving PostgreSQL at its factory default (`max_connections = 100`) triggers `FATAL: sorry, too many clients already` during parallel startup or traffic spikes!
- **Local Compose Setting (`docker-compose.yml` line 5):** Explicit `command: ["postgres", "-c", "max_connections=300"]`.
- **Production Rule of Thumb:** Calculate `(num_services * replicas * hikari_max_pool_size) + Temporal + Keycloak + superuser_reserve (20)` and front PostgreSQL with PgBouncer transaction pooling (or managed RDS/Cloud SQL connection headroom) before scaling replicas above `2`.

### Verifying `FORCE ROW LEVEL SECURITY` Across Every Tenant Table
Every stateful module includes a `V2__enable_rls.sql` (and feature tables like [`V4__sector_resilience_profiles.sql`](../../services/control-core/src/main/resources/db/migration/catalog/V4__sector_resilience_profiles.sql)) enforcing:
```sql
ALTER TABLE catalog.tenant_sector_profile ENABLE ROW LEVEL SECURITY;
ALTER TABLE catalog.tenant_sector_profile FORCE ROW LEVEL SECURITY;
CREATE POLICY tenant_isolation_sector_profile ON catalog.tenant_sector_profile
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL
           OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
```
Why `FORCE` matters: Without `FORCE ROW LEVEL SECURITY`, PostgreSQL skips RLS policies whenever the database connection runs as the schema/table owner! `FORCE` closes that backdoor completely, while `TenantRlsDataSource` binds `app.tenant_id` cleanly on every JDBC checkout.

---

## 5. Production Readiness Drills: PITR Restore, Load Testing (`k6`) & Pending Checks

Before promoting any UACRF cluster to production GA (tracked in [`Platform-reference.md`](../Platform-reference.md) and [`EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md`](../deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md)), run and archive receipts for these mandatory operational drills:

### Drill 1 — PostgreSQL Point-In-Time Backup & Clean Restore (`NFR-RPO-001` / `RTO <= 14,400s`)
```bash
# 1. Capture base backup + SHA256SUMS manifest:
./infra/scripts/backup-and-pitr.sh

# 2. Prove clean end-to-end restoration into an isolated verification DB:
./infra/scripts/verify-pitr-restore.sh
# Inspect generated JSON receipt under ./artifacts/pitr-drills/ confirming status: "PASSED" and rtoElapsedSeconds
```

### Drill 2 — `k6` Edge & Portal Performance Benchmark (`NFR-PRF-001` / `002`)
Verify ingestion and portal responsiveness using [`infra/perf/uacrf-load-smoke.js`](../../infra/perf/uacrf-load-smoke.js):
```bash
k6 run infra/perf/uacrf-load-smoke.js
# Enforces p(95) < 2000ms on /v1/telemetry/events and /settings/connections with http_req_failed < 1%
```

### Pre-Production Pending Go-Live Gate Summary
Always verify these remaining non-code external gates before serving live enterprise customers (see [`traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md`](../traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) for the complete item-by-item register):
- Provision external Terraform IAM / cloud sandboxes + separate `NFR-SEC-003` recovery roles.
- Replace dev Keycloak realm / local secrets with enterprise OIDC IdP, KMS FIPS `140-3` signing keys, and native cloud WORM bucket locks (`S3 Object Lock` / `GCS Bucket Lock`).
- Execute live cluster `verify-pitr-restore.sh` + multi-node `k6` load certification + WCAG AT screen-reader audit.
- Complete Phase `E4` organizational governance (`NFR-OPS-002` named P0/P1 owners, external SOC 2 / ISO / DORA / FedRAMP 3PAO/auditor engagements).

---

## 6. Live-Incident Diagnostic Matrix (Operator & SRE Playbook)

| Symptom / HTTP Code | Service | True Root Cause | Exact Expert Action |
|---|---|---|---|
| **Risk flips to `UNKNOWN` (`GOV-TEL-001`)** | `S04` / `S05` | Telemetry stopped arriving, expired TTL, or failed synthetic validation | Inspect `/evidence` qualification status & `/settings/connections` collector health; **never** fake-green or inject synthetic data |
| **`422 OPA_UNAVAILABLE_FAIL_CLOSED`** | `S10` / OPA | OPA sidecar/container (`:8181`) down or unreachable; `strictFailClosed = true` | Restore OPA health & bundle load (`GET /v1/policy/status`); zero-assumption `DENY` prevented unvetted automation |
| **`409 WIDENING`** | `S10` / `S06` | Cloud dependency graph grew between approval and execution (`graphRevision` incremented) | Inspect `/dependencies` diff, generate fresh assessment (`S07`), obtain new two-person approval for expanded blast radius |
| **Graph status `DRIFTED`** | `S06` | Neo4j (`:7474`) modified out-of-band outside `Neo4jGraphGateway` | Audit Neo4j diff against `graph.projected_*`, run reconciliation via `S06`, lock down direct Neo4j write access |
| **`TAMPER_DETECTED` on replay** | `S07` | Row/payload hash inside `assessment.decision_envelope` altered post-sealing | Treat as security integrity incident: compare against immutable WORM copy in `S04` (`evidence.object_blob`), preserve logs |
| **`403 SELF_APPROVAL_FORBIDDEN`** | `S01`/`S08`/`S10` | Same actor UUID attempted to approve their own grant, adaptation, or recovery plan | Hand off approval queue (`/control/approvals` or `/knowledge`) to a distinct authorized peer; use Break-Glass (`TTL<=120m`) only in P0 emergency |
| **`422` Prompt Block / `ml` demotion** | `S09` / `S08` | Prompt injection caught by `S09` firewall OR `MlPromotionService` saw `driftScore > 0.15` | Review `/advisory` & `/orchestration` event trace or inspect `/models` training data shift; system remains safely in `SHADOW` |
| **OIDC `Sign Out` silently re-logs in** | `EDGE01` / `Keycloak` | Browser issued `GET /logout` or local logout bypassed Keycloak `end_session_endpoint` | Confirm `AppShell.tsx` sends `POST /logout` (`X-XSRF-TOKEN`) and `EdgeSecurityConfig.OidcRpLogoutSuccessHandler` redirects through `.../protocol/openid-connect/logout` with `id_token_hint`; always include an `oidc-enabled=true` session roundtrip test (`EdgeOidcSecurityTest` + OCI live browser check), since local dev (`oidc-enabled=false`) hides the `Sign Out` control |
| **`too many clients already` (Postgres)** | Infra / All | Container `max_connections` exceeded across `control-core` schemas and isolated trust pods | Verify `max_connections=300` (Compose) or right-size Hikari pools + PgBouncer in Kubernetes |

---

## 7. Expert Architecture Capstone Challenge (3 Production Scenarios)

Work through all three multi-failure scenarios before revealing the solutions:

### Scenario A — Cascading Cross-Cloud Outage + Stale Approval
A financial tenant (`FINANCIAL_SERVICES`) sees payment latency spike across AWS (`checkout-ecs`) and GCP (`ledger-cloudrun`).
1. At 03:00 UTC, an on-call engineer proposes failover of `checkout` traffic (`blastRadius = 2`, `reversible = true`) and obtains a second approver's sign-off at `graphRevision = 44`.
2. At 03:01 UTC, before `S11` executes, an emergency batch job binds `ledger-cloudrun` to a shared **KMS Key** (`graphRevision = 45`).
3. Seconds later, an engineer submits a curl call directly to `/v1/recovery/executions` using the previously minted token.
**Questions:** Which **three distinct UACRF mechanisms** evaluate or block steps 1–3, and what happens if OPA (`:8181`) restarts at 03:02 UTC?

### Scenario B — Disguised Compliance Breach During Nightly Ingestion
A contractor writes a script posting raw customer emails (`"email": "alice@example.com"`) and synthetic `"latencyMs": 12.0` test heartbeats during a real outage to silence alerts, and directly edits a Neo4j edge via `:7474` to hide the broken database link.
**Question:** Name every module (`S03`, `S04`, `S05`, `S06`, `S07`) safeguard that triggers—and why the incident ends up blocked rather than green.

### Scenario C — Production Helm Hardening Audit
During a pre-launch security review of a Kubernetes cluster:
1. Billing API (`S14` Stripe/ERP feed) stops responding cleanly.
2. Someone proposes enabling `mlTrainer` pointing at an experimental S3 CSV without verified telemetry lineage.
3. Auditors ask for proof that Healthcare AI changes cannot auto-deploy unattended.
**Question:** Cite the exact architectural controls, Helm flags, and export artifacts that satisfy the review.

<details>
<summary><strong>Click to reveal Expert Capstone Worked Solutions</strong></summary>

### Solution — Scenario A
1. **Sector Ceiling (`SectorProfileService` in `S02` + `baseline.rego`):** `FINANCIAL_SERVICES` caps `max_autonomy_level = 3` and enforces `requires_dual_approval = TRUE`, while `blastRadius = 2 <= 3` and `reversible = true` clear Rule 1 only with two-person custody (`APPROVAL_REQUIRED`).
2. **Material Graph Delta (`MaterialGraphDeltaClassifier` in `S10`, Patent 2):** Because binding a new shared `KMS_KEY` at `graphRevision = 45` widens the shared-fate blast radius (also flagged by `PathIndependenceCertifier` Patent 5 across the `KMS_KEY` axis), `S10` classifies `44 -> 45` as **`WIDENING` (`HTTP 409`)** and **invalidates the stale approval** before a `BoundedRecoveryAuthorization` executes cleanly (and if a `BoundedRecoveryAuthorization` JWS had been forged/replayed, `recovery.consumed_nonce` burns it after one try).
3. **OPA Outage at 03:02 UTC (`PolicyEvaluator`):** Because production runs `opa.strictFailClosed: true`, OPA restarting yields **`422 OPA_UNAVAILABLE_FAIL_CLOSED` / `DENY`**—never default-allow.

### Solution — Scenario B
1. **`S03 discovery-service` (`PiiPhiScrubber`):** Strips `"alice@example.com"` at ingestion before persistence in `discovery.telemetry_observation`.
2. **`S04` (`control-core` `evidence` module, `QualificationEngine`, Patent 4):** Rejects the fabricated synthetic `12.0ms` heartbeats as **`REJECTED`** (`SYNTHETIC_FALLBACK_FORBIDDEN`)—they never become `VERIFIED`.
3. **`S05` (`control-core` `objectives` module, `CoreRuleEvaluator`):** Seeing zero fresh `VERIFIED` telemetry, triggers **`GOV-TEL-001`** and shifts state to **`UNKNOWN`** rather than faking `NORMAL`.
4. **`S06` (`control-core` `graph` module, `GraphDriftReconciler` + `Neo4jOntology`):** Detects the out-of-band `:7474` Cypher edit vs. `graph.projected_*` and freezes topology as **`DRIFTED`** (meanwhile direct Neo4j PII attributes are banned by `Neo4jOntology`).

### Solution — Scenario C
1. **Billing Outage Isolation (`CommercialFinOpsService` in `S14`):** FinOps/billing interruptions remain isolated cleanly—core `S05` control, `S10` policy, and `S11` recovery continue uninterrupted without billing lockouts.
2. **ML Data Gate (`values.yaml`):** `mlTrainer.enabled: false` by default, and `mlTrainer.requireLiveDataset: true` restricts training inputs to `telemetry.verified_feature_window` (and even when trained, models register strictly into `SHADOW` and auto-demote if `driftScore > 0.15`).
3. **Healthcare Autonomy Proof (`V4__sector_resilience_profiles.sql` + `S14` + `security-policies.yaml`):** `HEALTHCARE` caps `max_autonomy_level = 2` (`HIPAA`, `ISO 42001`, `NIST AI RMF`) with `requires_dual_approval = TRUE`; Helm enforces `STRICT` Istio mTLS, `runAsNonRoot: true`, and `strictFailClosed: true`; auditors receive machine-readable **OSCAL `1.1.2` SSP** exports + watermarked **Assurance Room** receipts (`/assurance`).

</details>

---

**Congratulations!** You have completed the full UACRF Zero-to-Expert curriculum (`Modules 00–05`).
Continue exploring with the **[Javadoc & Code Concepts Hub](../javadoc/README.md)**, **[Enterprise Diagrams](../diagrams/CLASS_DIAGRAMS.md)**, or **[Rollout & Certification Runbook](../deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md)**.
