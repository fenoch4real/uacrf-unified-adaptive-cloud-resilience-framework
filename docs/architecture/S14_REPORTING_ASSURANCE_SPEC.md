# S14 Commercial Metering, Regulatory Crosswalk & Assurance Rooms Specification

> **Purpose:** Bridges operational resilience engineering with executive SKU metering, 13-framework regulatory mapping, OSCAL 1.1.2 SSP export, signed CloudEvents webhooks, and watermarked external auditor portals.

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S14** Reporting & Assurance | `services/control-core` (`reporting` module) | `8082` | `uacrf_core` (`reporting` schema) | SKU metering, Stripe billing, 13-framework crosswalk, OSCAL 1.1.2 SSP, webhooks, Assurance Rooms |

---

## Core Requirements & Invariants

1. **Automatic & API Commercial Asset Metering (`/v1/reporting/metering`):** Records tamper-evident usage events (`PROTECTED_SERVICE_ASSET`, `PROTECTED_AGENT_WORKLOAD`, `ASSESSMENT_UNIT`, `ASSURANCE_ROOM_ACCESS`, `CONTINUOUS_ASSURANCE_EVAL`, `BOUNDED_RECOVERY`) automatically via `MeteringRecorder` on service/agent onboarding, `S07` assessments, and `S14` Assurance Room creation, partitioned by tenant, environment, and cloud provider with SHA-256 event digests, billing-outage isolation, and transactional outbox emission.

2. **Multi-Framework Common Control Crosswalk (`/v1/reporting/crosswalk`):** Exposes live machine-readable and operator-viewable mappings connecting implemented UACRF technical controls (`S01`–`S14`, `P1`–`P7`, RLS, WORM, FIPS, CI gates) across all **13 standards** (`SOC 2`, `ISO 27001`, `ISO 22301`, `GDPR / CCPA`, `ISO 42001`, `NIST AI RMF / EU AI Act`, `EU DORA`, `UK PRA / FCA / NYDFS`, `PCI DSS v4.0`, `HIPAA`, `FedRAMP`, `EU NIS2 / NERC CIP`, and `NIST SSDF / SLSA`), while formal third-party audits remain external `Phase E4` prerequisites.

3. **Watermarked Time-Bound External Assurance Rooms (`/v1/assurance-rooms`):** Allows authorized stewards to mint short-lived, read-only auditor bundles watermarked with the auditor organization, tenant ID, expiration timestamp, and canonical bundle SHA-256 digest (`ComplianceAssuranceService`). Enforces token hash verification (`403 INVALID_ASSURANCE_TOKEN`) and strict expiration (`410 ASSURANCE_ROOM_EXPIRED`), accessible interactively through `EDGE01` and `UX01` (`/assurance`).

4. **OSCAL 1.1.2 SSP, Stripe Checkout Billing, Ecosystem Integrations & Signed CloudEvents Webhooks:** Exports machine-readable OSCAL `1.1.2` SSP packages (`/v1/reporting/oscal-ssp`), 6-role commercial RACI lifecycles & ERP CSV/JSON billing exports (`/v1/reporting/engagements*`, `/v1/reporting/erp-export`), and SSRF-checked HMAC-SHA256 (`X-UACRF-Signature-256`) signed CloudEvents webhooks (`/v1/reporting/webhooks*`). `CommercialBillingService` (`V6`, `V7`) drives self-serve/invoice billing, AES-GCM encrypted per-tenant gateway keys (`/v1/reporting/billing/*`), Stripe Checkout sessions, and HMAC-SHA256 `Stripe-Signature` webhook settlement (`/v1/reporting/billing/stripe-webhook`), alongside `EcosystemIntegrationService` (`V8`, `/v1/reporting/integrations/oncall-freeze`, `/v1/reporting/integrations/chatops-dispatch`).
