# UACRF Technical Approach & Enterprise Regulatory Compliance Specification (Rev 23 Alignment)

> **Purpose:** Translates the end-to-end capabilities of `UACRF_Technical_Approach_v1.0_rev23` into clear architectural specifications, simple verifiable requirements, and a unified Common Control Framework spanning `S01`–`S14` and `P1`–`P7`.

---

## 1. End-to-End Platform Capabilities & Requirements Summary

The UACRF Technical Approach organizes resilience engineering and enterprise assurance into nine cohesive capability pillars. Every capability below maps directly to concrete **Spring Modulith domains (`control-core`)**, isolated trust services (`discovery`, `recovery`, `advisory`, `edge`, `ui`), automated tests, and regulatory controls.

### 1.1 Identity, Segregation of Duties & Bounded Authority (`S01`, `S10`, `P3`)
- **Explicit Identity Typing:** Every user, workload, and agent identity is typed (`HUMAN`, `SYSTEM`, `AGENT`) with zero runtime permissions granted on initial admission.
- **Two-Person Separation & Nonce Ledger:** Privilege grants require independent human two-person approval, and consequential recovery uses short-lived, single-use, audience-bound RS256 envelopes (`BoundedRecoveryAuthorization`) backed by an atomic nonce ledger.

### 1.2 Customer Journeys, Service Catalog & Protected Agent Workloads (`S02`, `FR-AWL-001..012`)
- **Separated Inventory:** Conventional services and Protected Customer Agent Workloads (`SINGLE_AGENT`, `MULTI_AGENT`) are inventoried cleanly without distorting telemetry ratios.
- **Journey & Impact Profiles:** Business-critical Customer Journeys bind ordered steps, capability criticality (`REQUIRED`, `OPTIONAL`, `UNKNOWN`), shared resources (`MODEL`, `KNOWLEDGE`, `TOOL`, `MEMORY`, `IDENTITY`, `RUNTIME`), and independently reviewed `JourneyImpactProfile` revisions.

### 1.3 Multi-Cloud Discovery, Privacy Scrubbing & WORM Evidence Qualification (`S03`, `S04`, `P4`)
- **Federated Discovery & Redaction:** Multi-cloud and OTel signals (`GCP`, `AWS`, `Azure`, `OCI`, `OTel`) ingest through `TelemetryAdapter` SPI while stripping PII, PHI, PCI PANs, and secrets (`PiiPhiScrubber`) before storage.
- **No-Synthetic-Fallback & WORM Lock:** `QualificationEngine` enforces freshness TTLs, graph-revision binding, 6-aspect empirical AI checks (`endpoint_availability`, `latency_p95`, `model_quality`, `subgroup_safety`, `feature_freshness`, `fallback_capacity`), S3 Object Lock persistence, and `422 SYNTHETIC_FALLBACK_FORBIDDEN` on unverified sources.

### 1.4 Canonical Knowledge Graph & Anti-Tamper Projection (`S06`)
- **Sole Graph Writer:** `S06` enforces the canonical `58`-node-label and `55`-relationship-type ontology (`Neo4jOntology`) with prohibited-property blocking (never storing raw logs, SSNs, cards, or credentials).
- **Non-Causation & Drift:** `UNCERTAIN` edges remain visually distinct with non-causation warnings, while `GraphDriftReconciler` continuously catches divergence between PostgreSQL revisions and Neo4j state.

### 1.5 Journey Assessment, Path Independence & Decision Sealing (`S07`, `P1`, `P5`)
- **9-Domain Path Proof:** Read-only assessments verify primary vs. alternate failover separation across correlation domains (`REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, `VENDOR`).
- **Signed Envelopes & Replay:** Independent review seals reports into canonical RFC 8785 SHA-256 + RS256 JWS `DecisionEnvelope`s verified via replay (`VERIFIED` vs. `TAMPER_DETECTED`).

### 1.6 Continuous SLO Objectives, Policy Gate & Pre-Execution Delta Check (`S05`, `S10`, `P2`)
- **Zero-Assumption Risk Rules:** Versioned SLI/SLO/RTO/RPO rules evaluate risk continuously and transition to `UNKNOWN` when telemetry is missing or stale.
- **OPA & Graph Delta Guard:** `S10` evaluates OPA Rego policies (`DENY`, `RECOMMEND`, `APPROVAL_REQUIRED`, `PREAUTHORIZED`), blocks self-approval, and runs `MaterialGraphDeltaClassifier` (`P2`) immediately before execution to invalidate widened blast radii.

### 1.7 Durable Recovery Orchestration, Validation DAG & Compensation (`S11`, `P6`)
- **Crash-Proof Sagas:** Temporal workflows (`RecoveryWorkflow`) enforce kill-switch state, token expiry, tenant/audience match, target allowlists, and single-use nonce consumption before calling `ProviderActionAdapter`s.
- **8-Layer Gate & Auto-Undo:** Completion requires passing all mandatory layers of the 8-layer Validation DAG (through synthetic customer-journey probes); any failure triggers automatic compensation (`compensate()`).

### 1.8 Governed Knowledge, Learning Closures, Fault Experiments & Advisory Dissent (`S08`, `S09`, `S12`, `S13`, `P7`)
- **Verified Learning & Guarded Drills:** Approved runbooks remain reference-only (`S08`); learning items require verified SHA-256 artifact digests before closing (`S12`); chaos experiments halt when SLO guardrails breach (`S13`); the Paper §10.5 quantitative shadow model ($r(t)$, $S(t)$, $RCI$, $ER$) benchmarks performance non-authoritatively.
- **Sandboxed AI & Critic Dissent:** Solution-Specific Agent Advisors (`S09`) run behind a prompt-injection and SSRF firewall, token budgets, kill switches, and permutation-invariant arbitration (`P7`) that never suppresses blocking Critic dissent.

### 1.9 Commercial Metering, External Assurance Rooms & Multi-Cloud DevSecOps (`S14`, `uacrf-crypto`, `EDGE01`, `UX01`)
- **Commercial & Auditor Proof:** `S14` (`control-core` `reporting` module) meters protected assets/evaluations, computes 13-framework crosswalks, exports OSCAL 1.1.2 SSPs, and serves time-bound watermarked External Assurance Rooms.
- **Supply-Chain & Runtime Hardening:** Deployment enforces non-root containers, Kubernetes `NetworkPolicy`, Istio `STRICT` mTLS, multi-cloud KMS/WORM storage, FIPS 140-3 crypto profiles, PITR snapshots, and SSDF CI gates (`Gitleaks`, `Trivy`, `CodeQL`, `CycloneDX SBOM`, `Cosign`).

---

## 2. Unified Common Control Framework (CCF)

Rather than building fragmented compliance silos, UACRF implements a unified **Common Control Framework (CCF)** mapped across three enterprise adoption waves:

| Adoption Wave | Standards & Frameworks | UACRF Technical Enforcement |
|---|---|---|
| **Wave 1: Enterprise Baseline & Supply Chain** | **SOC 2 Type I & II** (`CC1`–`CC9`), **ISO/IEC 27001** (`27017`/`27018`), **ISO/IEC 22301**, **GDPR / CCPA-CPRA / ISO 27701**, **NIST SP 800-218 (SSDF)** & **SLSA** | `EDGE01` OAuth2 JWT + CSP headers, PostgreSQL `FORCE ROW LEVEL SECURITY`, Kafka outbox relay, S3 Object Lock WORM storage, pre-storage PII scrubbing, CycloneDX SBOM, Trivy/Gitleaks/CodeQL gates, PITR scripts, and `S14` Assurance Rooms |
| **Wave 2: Financial & Regulated AI** | **EU DORA**, **UK PRA/FCA Operational Resilience**, **US FFIEC / NYDFS 23 NYCRR 500**, **PCI DSS v4.0**, **ISO/IEC 42001**, **NIST AI RMF 1.0 + GenAI Profile**, **EU AI Act** | `CustomerJourney` impact tolerances (`S02`), `P5` cross-cloud path independence across `AWS`/`GCP`/`Azure`/`OCI` (`S07`), fault drills (`S13`), `P1` signed envelopes, PCI PAN redaction + CDE segmentation, 6-aspect customer AI verification (`S04`), and `S09` human oversight + Critic dissent |
| **Wave 3: Healthcare, Energy & Public Sector** | **HIPAA / HITECH + HITRUST CSF**, **FedRAMP (NIST SP 800-53 Rev 5) / StateRAMP**, **EU NIS2**, **NERC CIP** | Pre-storage PHI/SSN redaction (`S03`/`S09`), sovereign multi-cloud Terraform regions, `FipsCryptoProfile` (`RSA >= 3072` + KMS abstraction), zero standing execution privilege (`P3`), and hardened non-root Helm/Istio mTLS deployments |

### Practical Stack Placement: Inputs, Runtime Enforcement & GRC/Auditor Outputs
Aligned with the NJBEI 2026 research paper (*Signals & AI Advise; Verified Policy Decides*, [`ADR-002`](../adr/ADR-002-advice-not-authority.md)) and its **7 Core Patents (`P1`–`P7`)**, UACRF complements rather than replaces existing GRC platforms (ServiceNow GRC, Vanta, Drata), observability pipelines (OpenTelemetry, Prometheus, Datadog), and third-party auditors:
1. **Inputs (Read-Only):** Polls multi-cloud APIs, OpenTelemetry (`:4317`/`:4318`), and CI PR plans (`uacrf-ci-gate.sh`) with PII/PHI scrubbing (`S03`) and zero production write keys.
2. **Runtime Backbone (`P1`–`P7`):** Translates telemetry under `P4` No-Synthetic-Fallback rules (`S04`) into business `CustomerJourney` exposure (`S02`), `P5` path-independence certification (`S07`), fail-closed OPA + two-person approval guarded by `P2` graph-delta checks (`S10`), `P3` single-use tokens + `P6` 8-layer reversible recovery (`S11`), `P7` Critic-preserving advisory (`S09`), and WORM/`P1`-sealed receipts.
3. **GRC & Auditor Outputs (`S14`):** Emits HMAC-signed CloudEvents webhooks, **OSCAL `1.1.2` SSP JSON** exports, 13-framework crosswalks, and watermarked expiring **Assurance Rooms** (`/assurance`), while legal DPAs/BAAs, corporate policies, and CPA/3PAO sign-offs remain organizational `Phase E4` workflows (see [ENTERPRISE_COMPLIANCE_AND_ROADMAP.md](../compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md)).

---

## 3. Product Suite Alignment (`Assess`, `Control`, `Recover`, `Evidence`)

| UACRF Product Pillar | Primary Services & UI Routes | Core Customer Outcome |
|---|---|---|
| **Assess** | `S02`, `S06`, `S07` (`/journeys`, `/agents`, `/dependencies`, `/ai-dependencies`, `/assess`) | Discovers true multi-cloud and AI blast radius, flags unconfirmed links without implying causation, certifies failover path independence (`P5`), and seals review-verified reports (`P1`). |
| **Control** | `S05`, `S10` (`/control`, `/settings/access`) | Continuously evaluates versioned SLO/RTO/RPO and Appendix I rules, enforces zero-assumption `UNKNOWN` handling, runs live OPA Rego policy gates, and prevents stale-topology actions (`P2`). |
| **Recover** | `S11` (`/recover`) | Executes bounded, single-use Temporal workflows (`P3`) behind an instant kill switch and confirms restoration via the 8-layer P6 Validation DAG before declaring recovery complete. |
| **Evidence & Assurance** | `S04`, `S08`, `S09`, `S12`, `S13`, `S14` (`/evidence`, `/knowledge`, `/advisory`, `/assurance`) | Blocks synthetic fallback claims, locks empirical records into WORM storage, preserves advisory Critic dissent (`P7`), enforces verified learning closure, and exposes watermarked auditor Assurance Rooms. |
