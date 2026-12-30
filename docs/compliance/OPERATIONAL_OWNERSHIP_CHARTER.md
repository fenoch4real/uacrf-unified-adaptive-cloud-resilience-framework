# UACRF Operational Ownership, Support & Security Charter (`NFR-OPS-002` / `Phase E4`)

> Governs general-availability operational accountability across UACRF services (`S01`–`S14`, `EDGE01`, `UX01`). Technical enforcement resides in the platform; corporate legal entity appointments complete during `Phase E4` organizational onboarding.

## 1. Accountable Ownership Roster (GA Governance Slots)
| Role | Primary Functional Ownership | Escalation SLA | Verification Artifact |
|---|---|---|---|
| **Product Owner** | Commercial SKU scope (`Assess`, `Control`, `Recover`, `Evidence`), QVR reviews, claim governance | 4 business hours | `S14 commercial_engagement` |
| **Engineering Owner** | Service architecture (`S01`–`S14`), CI SSDF supply-chain gates, schema migrations | 30 min (P1) | `GitHub Actions ci.yml` |
| **Operational / SRE Owner** | Kubernetes HA (`Helm`), Temporal workers, OTel alerts, PostgreSQL PITR drills (`SOURCE_DB=uacrf_core` plus isolated `uacrf_discovery`, `uacrf_recovery`, `uacrf_advisory`) | 15 min (P0) | `verify-pitr-restore.sh` |
| **Security Owner (CISO Desk)** | Keycloak OIDC, PostgreSQL RLS, FIPS 140-3 KMS custody, OPA policy bundles, break-glass reviews | 15 min (P0/Sec) | `S10 break_glass`, `S04 WORM` |
| **Customer Support Lead** | Tenant onboarding RACI clearance (`FR-PRD-006`), external Assurance Room provisioning | 2 hours (P1) | `S14 assurance_room` |
| **Documentation & Compliance Lead** | OSCAL 1.1.2 SSP maintenance, SOC 2 Type I/II & ISO 27001/42001 evidence packs | 1 business day | `collect-soc2-evidence.sh` |

## 2. Production SLA & Continuity Targets
- **Control Plane Availability Objective (`NFR-AVL-001`):** 99.9% monthly (enforced via `replicas >= 2`, `PodDisruptionBudget`, independent execution separation `NFR-RES-001`).
- **Continuity Targets (`NFR-RPO-001`):** `RPO <= 15 minutes` (continuous WAL archiving), `RTO <= 4 hours` (verified via automated restore script `infra/scripts/verify-pitr-restore.sh`).
- **Two-Person Independence (`NFR-SEC-003`):** Discovery identities are strictly read-only and physically segregated from `S10`/`S11` P3 bounded recovery identities.
