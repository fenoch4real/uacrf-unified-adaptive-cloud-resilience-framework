# Enterprise Production & Regulatory Compliance Progression (Phases E1–E4)

> UACRF builds upon its core **Spring Modulith `control-core` (`:8082`) + isolated trust-pod** foundation (`M0`–`M8`) through three implemented technical hardening stages (`E1`–`E3`), culminating in organizational compliance certification (`E4`) across **SOC 2 Type I & Type II, ISO/IEC 27001/22301/42001, GDPR/ISO 27701, EU DORA, UK PRA/FCA, PCI DSS v4.0, HIPAA/HITECH, NIST AI RMF, EU AI Act, FedRAMP/FIPS 140-3, and NIST SSDF/SLSA**.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    M8["Core Platform (M0-M8 Verified)"] --> E1["E1 COMPLETE: Zero-Trust JWT, RLS, Kafka Outbox, Live OPA & S3 WORM"]
    E1 --> E2["E2 COMPLETE: Temporal SDK, Multi-Cloud/PII, LLM SPI & S14 Assurance"]
    E2 --> E3["E3 COMPLETE: Distroless/Helm/Terraform, FIPS 140-3 & SSDF CI"]
    E3 --> E4["E4 NEXT (Organizational): CPA Audits, ISMS Program & Sector Attestations"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class M8,E3 coreStyle;
    class E2 advisoryStyle;
    class E1 storageStyle;
```

---

## Phase E1: Core Enterprise Security & Distributed Event Spine (`COMPLETE`)
Phase E1 hardens tenant boundaries, asynchronous event transport, and cryptographic evidence immutability:
- **E1.1 Identity Federation & Database Isolation:** `EdgeSecurityConfig` enforces OAuth2 Bearer JWT authentication along with Content Security Policy and clickjacking headers at `EDGE01`, while `TenantRlsSession` and `V2__enable_rls.sql` enforce PostgreSQL `FORCE ROW LEVEL SECURITY` across all `12` database schemas (`9` isolated Spring Modulith schemas in `control-core` + `discovery` + `recovery` + `advisory`).
- **E1.2 Asynchronous Outbox Relay:** `OutboxKafkaRelay` (`libs/uacrf-outbox`) reliably publishes transactional outbox events to Redpanda/Kafka partitions (`docker-compose.yml`), verified against live Kafka and PostgreSQL containers.
- **E1.3 Live OPA & WORM Object Lock:** `ObjectLockWormClient` writes immutable governance-locked evidence objects into S3-compatible WORM storage (`localstack/localstack:3.8` integration-verified), and `S10` executes policy decisions against live `openpolicyagent/opa:1.0.0`.
- **E1.4 Neo4j Schema Boot & Drift Scanner:** `docker-compose.yml` applies Neo4j constraints on startup, while `GraphDriftReconciler` (`S06`) detects topology divergence between PostgreSQL revisions and Neo4j state (`PROJECTED` vs. `DRIFTED`).

## Phase E2: Durable Workflows, Multi-Cloud/AI Adapters & `S14` Assurance (`COMPLETE`)
Phase E2 introduces durable orchestration, multi-cloud discovery and recovery adapters, privacy sanitization, and external assurance reporting:
- **E2.1 Temporal Durable Recovery Orchestrator (`S11`):** `RecoveryWorkflow` and `RecoveryActivities` (`io.temporal:temporal-sdk`) orchestrate bounded recovery actions, run the 8-layer P6 validation checks, and execute automatic saga compensation when mandatory checks fail (`TemporalRecoveryWorkflowTest`).
- **E2.2 Multi-Cloud Collectors & PII/PHI Redaction (`S03`, `S11`):** `AwsTelemetryAdapter`, `GcpTelemetryAdapter`, `AzureTelemetryAdapter`, `OciTelemetryAdapter`, and `OtelReceiverAdapter` implement the `TelemetryAdapter` SPI cleanly, while `PiiPhiScrubber` strips emails, SSNs, PCI PANs, and cloud/Bearer secrets before storage or outbox emission; `CloudTrafficFailoverAdapter` extends P3 bounded execution and compensation across all four clouds.
- **E2.3 Sandboxed Enterprise LLM Gateway (`S09`):** `EnterpriseLlmGateway` enforces SSRF metadata blocking, strips PII from outbound prompts, constrains outputs to non-authoritative summaries, and falls back deterministically while keeping blocking Critic dissent unresolved.
- **E2.4 Commercial Metering & External Assurance Rooms (`S14`):** `services/control-core` (`reporting` module, port `8082`, schema `reporting.*` in PostgreSQL with RLS) records protected asset and evaluation metering, provides a live 13-framework technical compliance crosswalk (`ComplianceAssuranceService` covering SOC 2, ISO 27001/22301/42001, GDPR/CCPA, EU DORA, UK PRA/FCA/NYDFS, PCI DSS v4.0, NIST AI RMF/EU AI Act, HIPAA, FedRAMP, EU NIS2/NERC CIP, and NIST SSDF/SLSA), and issues time-bound, cryptographically watermarked auditor Assurance Rooms exposed via `EDGE01` and `UX01` (`/assurance`).

## Phase E3: Supply-Chain Integrity, Multi-Cloud IaC & Compliance Automation (`COMPLETE`)
Phase E3 packages the platform for hardened production operation and verifiable software supply-chain security:
- **E3.1 Containerization, Helm, Terraform & PITR Recovery:** Provides multi-stage non-root distroless packaging (`Dockerfile.service`), Kubernetes Helm templates (`infra/helm/uacrf/` with default-deny `NetworkPolicy`, Istio `STRICT` mTLS `PeerAuthentication`, non-root security contexts, and `PodDisruptionBudget`), multi-cloud KMS/WORM Terraform IaC (`infra/terraform/main.tf` covering AWS, GCP, Azure, and OCI), and point-in-time recovery scripting (`infra/scripts/backup-and-pitr.sh`).
- **E3.2 FIPS 140-3 Cryptography & KMS Provider Abstraction (`uacrf-crypto`):** `FipsCryptoProfile` and `VaultOrCloudKmsProvider` enforce minimum `3072`-bit RSA key strength under FIPS mode before signing authorizations or decision envelopes.
- **E3.3 NIST SSDF & SLSA CI Gates:** `.github/workflows/ci.yml` integrates Gitleaks secret scanning, Trivy vulnerability and IaC scanning, CodeQL Java SAST, CycloneDX SBOM generation, and Cosign signing readiness.
- **E3.4 Automated Technical Evidence Collection:** `infra/scripts/collect-soc2-evidence.sh` exports signed manifests combining Rego policies, Neo4j ontology catalogs, traceability state, commit metadata, and JUnit XML results.

## Phase E4: External Audits & Organizational Compliance Program (`NEXT`)
With all technical controls implemented in code and infrastructure definitions, organizational certification completes through independent attestation:
- **Corporate Governance & ISMS:** Formalize incident response plans (IRP), vendor risk assessments, personnel background screening, endpoint hardening, and internal audit reviews.
- **SOC 2 Type I & Type II / ISO 27001 / ISO 42001:** Complete CPA and accredited registrar assessments over sustained production operation, leveraging `S14` Assurance Rooms and automated evidence packs.
- **Sector-Specific Attestations:** Execute Business Associate Agreements (BAA) for HIPAA workloads, Qualified Security Assessor (QSA) scans where PCI Cardholder Data Environments apply, financial-entity ICT registers for EU DORA / UK PRA, and 3PAO/agency sponsorship for FedRAMP authorizations.

---

## How UACRF Sits Alongside Industry Standards & Existing Enterprise Tools (Practical Operating Model)

In alignment with the UACRF research paper (*Fabiyi & Yeboah, NJBEI Review 2026*) and core invariant (**Signals & AI Advise; Verified Policy Decides**, [`ADR-002`](../adr/ADR-002-advice-not-authority.md)), **UACRF does not replace your GRC checklist platform (ServiceNow GRC, Vanta, Drata), your observability pipelines (`OpenTelemetry`, Datadog, Prometheus), your corporate identity provider, or your external auditors.** Instead, UACRF operates underneath them as the **continuous runtime control & cryptographic evidence layer**, backed by its **7 Core Patent claims (`P1`–`P7`)** and mapped across its **Common Control Framework (`15` controls → `13` regulatory standards)**:

| Standard Family | Traditional Operational Gap | Practical Role & Patent Mechanisms (`P1`–`P7`) | Output / Integration Hook |
|---|---|---|---|
| **Operational Resilience & Continuity** (`EU DORA`, `ISO 22301`, `UK PRA/FCA`, `NYDFS 23 NYCRR 500`) | Impact tolerances and failover maps sit in static spreadsheets that go stale on deploy | Turns Important Business Services into live `CustomerJourney` impact profiles (`S02`), maps ICT & third-party blast radius in Neo4j (`S06`), tests **9-axis failover independence (`P5`, `S07`)**, and logs guarded DR/chaos drills (`S13`). | Signed `P1` `DecisionEnvelope` receipts + ICT dependency graphs |
| **Security, Access & Data Privacy** (`SOC 2 CC1–CC9`, `ISO 27001/27017/27018`, `PCI DSS v4.0`, `HIPAA`, `GDPR / CCPA`) | Auditors lack runtime proof that RBAC, authentic evidence, tenant boundaries, and secret/PHI scrubbing held during incidents | `EDGE01` + Keycloak enforce OIDC PKCE/JWT, Postgres enforces `FORCE ROW LEVEL SECURITY` across all `12` schemas, `S03`/`S09` scrub PCI PANs, SSNs, and PHI *before* storage or external LLM calls (`PiiPhiScrubber`), and `S04` enforces **`P4` No-Synthetic-Fallback** + immutable **WORM Object Lock** blobs. | CloudEvents webhooks to GRC/SIEM + verified WORM digests (`/evidence`) |
| **AI Governance** (`ISO/IEC 42001`, `NIST AI RMF 1.0`, `EU AI Act`) | Governance teams lack empirical model fallback verification, prompt-injection barriers, and preserved risk dissent | Governs customer AI workloads (`/agents`, `/ai-dependencies`) with 6 empirical fallback checks (`S04`) and wraps UACRF's own advisory layer (`S09`) in a `422` prompt-injection firewall + **`P7` non-majority Critic dissent preservation** + `SHADOW` ML drift auto-demotion (`> 0.15`, `S08`). | Audited AI dependency lineage + Model Card promotion ledgers (`/models`, `/orchestration`) |
| **Government, Critical Infra & Supply Chain** (`FedRAMP / NIST 800-53`, `OSCAL 1.1.2`, `EU NIS2`, `NERC CIP`, `NIST SSDF / SLSA`) | Preparing OSCAL system security packages and verifying bounded execution & supply-chain hygiene takes weeks per audit | Enforces `FipsCryptoProfile` (`RSA >= 3072` + KMS), Istio `STRICT` mTLS Helm defaults, `SectorProfileService` autonomy ceilings (`Level 2` max + dual approval for Gov/Health/Energy), **`P2` `409 WIDENING`** topology delta guards, **`P3` single-use tokens**, **`P6` 8-layer recovery auto-undo**, and CI gates (`CycloneDX SBOM`, `Trivy`, `Gitleaks`, `CodeQL`). | Machine-readable **OSCAL `1.1.2` SSP JSON** + expiring watermarked **Assurance Rooms** (`/assurance`) |

* **Inbound Integration (No App Instrumentation Lock-In):** Connects read-only to AWS, GCP, Azure, OCI, OpenTelemetry (`:4317`/`:4318`), Prometheus, Datadog, PagerDuty, and GitHub CI SPOF checks (`uacrf-ci-gate.sh`)—requiring zero proprietary agents inside application containers.
* **Clear Responsibility Boundary (`Phase E4`):** UACRF supplies continuous technical enforcement and cryptographically signed runtime receipts; your organization retains ownership of written ISMS/IRP policies, executed DPAs/BAAs, named on-call roles (`OPERATIONAL_OWNERSHIP_CHARTER.md`), and external CPA/QSA/3PAO sign-offs.
