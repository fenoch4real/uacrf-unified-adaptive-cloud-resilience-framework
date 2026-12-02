# S02 Catalog, Protected Agent Workloads & Customer Journeys Specification

> **Purpose:** Models what an enterprise runs and what business outcomes must survive failure—keeping conventional services separate from autonomous customer AI agents and binding 5 critical sector resilience profiles.

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S02** Catalog & Journeys | `services/catalog-service` | `8083` | `uacrf_catalog` | Services, Protected AI Agents, shared resources, Customer Journeys, compute aliases, 5 Sector Profiles |

---

## Core Requirements & Invariants

1. **Service & Agent Separation:** Maintain independent views for Conventional Services (`GET /v1/services`) and Protected Customer Agent Workloads (`GET /v1/agent-workloads`, `SINGLE_AGENT` or `MULTI_AGENT`), creating internal `AGENT_ANCHOR` rows for standalone agents without distorting conventional service metrics.

2. **Immutable Workload Revisions:** Store cryptographically hashed `agent_workload_version` manifests (`CanonicalJson`) and require distinct-author activation before a new agent version goes live (`FR-AWL-001..012`).

3. **Customer Journeys & Impact Profiles:** Organize services and AI capabilities into ordered `customer_journey` steps with criticality tiers (`REQUIRED`, `OPTIONAL`, `UNKNOWN`) and versioned `journey_impact_profile` workflows (`DRAFT -> SUBMITTED -> APPROVED/REJECTED`, enforcing `reviewer != author`).

4. **Shared Resource Lineage:** Track shared dependencies across `MODEL`, `KNOWLEDGE`, `TOOL`, `MEMORY`, `IDENTITY`, and `RUNTIME` assets so hidden concentration risks surface before failover.

5. **Critical Sector Resilience Profiles (`V4__sector_resilience_profiles.sql` — `SectorProfileService`):**
   - Operationalize NJBEI 2026 Table 7/Table 8 profiles (`FINANCIAL_SERVICES`, `HEALTHCARE`, `GOVERNMENT`, `TELECOMMUNICATIONS`, `ENERGY_INDUSTRIAL`, plus `GENERAL_ENTERPRISE`) via `GET /v1/sectors/templates` and `GET/PUT /v1/sectors/profile`.
   - Bind recommended regulatory crosswalks, governed-autonomy ceilings (`0..4`), and mandatory dual-approval rules per sector.
