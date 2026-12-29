# S02 Catalog, Protected Agent Workloads & Customer Journeys Specification

> **Purpose:** Models what an enterprise runs and what business outcomes must survive failure—keeping conventional services separate from autonomous customer AI agents and binding 6 critical sector resilience profiles.

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S02** Catalog & Journeys | `services/control-core` (`catalog` module) | `8082` | `uacrf_core` (`catalog` schema) | Services, Protected AI Agents, shared resources, Customer Journeys, `/rollups`, compute aliases, 6 Sector Profiles |

---

## Core Requirements & Invariants

1. **Service & Agent Separation:** Maintain independent views for Conventional Services (`GET /v1/services`) and Protected Customer Agent Workloads (`GET /v1/agent-workloads`, `SINGLE_AGENT` or `MULTI_AGENT`), creating internal `AGENT_ANCHOR` rows for standalone agents without distorting conventional service metrics.

2. **Immutable Workload Revisions:** Store cryptographically hashed `agent_workload_version` manifests (`CanonicalJson`) and require distinct-author activation before a new agent version goes live (`FR-AWL-001..012`).

3. **Customer Journeys, Capability Spine & Impact Profiles:** Organize services and AI capabilities into ordered `customer_journey` steps with criticality tiers (`REQUIRED`, `OPTIONAL`, `UNKNOWN`), expose aggregated journey rollups (`GET /v1/customer-journeys/rollups`) for upward risk propagation in `UX01` (`/control`, `/assess`, `/`), automatically link capabilities during `/setup` and `/services`, and enforce versioned `journey_impact_profile` workflows (`DRAFT -> SUBMITTED -> APPROVED/REJECTED`, `reviewer != author`). Automatically emit `PROTECTED_SERVICE_ASSET` / `PROTECTED_AGENT_WORKLOAD` metering events into `S14` via `MeteringRecorder`.

4. **Shared Resource Lineage:** Track shared dependencies across `MODEL`, `KNOWLEDGE`, `TOOL`, `MEMORY`, `IDENTITY`, and `RUNTIME` assets so hidden concentration risks surface before failover.

5. **Critical Sector Resilience Profiles (`V4__sector_resilience_profiles.sql` — `SectorProfileService`):**
   - Operationalize NJBEI 2026 Table 7/Table 8 profiles (`FINANCIAL_SERVICES`, `HEALTHCARE`, `GOVERNMENT`, `TELECOMMUNICATIONS`, `ENERGY_INDUSTRIAL`, plus `GENERAL_ENTERPRISE`) via `GET /v1/sectors/templates` and `GET/PUT /v1/sectors/profile`.
   - Bind recommended regulatory crosswalks, governed-autonomy ceilings (`0..4`), and mandatory dual-approval rules per sector.

6. **Multi-Cloud Compute Placements & Provider Resource Aliases (`V3__compute_placement_and_aliases.sql` — `ComputeAndAliasService`):** Track normalized cluster/compute placements (`GET/POST /v1/compute-placements` across `EKS`, `AKS`, `GKE`, `OKE`, `ECS`, `LAMBDA`, `CLOUD_RUN`, etc.) and external cloud resource IDs (`GET/POST /v1/provider-aliases` — AWS ARNs, GCP selfLinks, Azure ARM IDs, OCI OCIDs) so multi-cloud discovery correlates resources cleanly.
