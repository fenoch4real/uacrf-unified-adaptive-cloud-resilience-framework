# S01 Identity, Ownership & Separation-of-Duties Specification

> **Purpose:** Root identity, multi-tenant principal admission, independent two-person privilege grants, and short-lived RS256 delegation exchange (`EDGE01` internal-only).

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S01** Identity & Delegation | `services/control-core` (`identity` module) | `8082` | `uacrf_core` (`foundation` schema) | Principal admission, two-person grant decisions, `30s` RS256 delegation JWTs |

---

## Core Requirements & Invariants

1. **Explicit Identity Typing:** Admit `HUMAN`, `SYSTEM`, and `AGENT` principals within strict tenant and environment boundaries (`foundation.principal`), granting zero active memberships upon initial admission (`runtimeEffect: NONE`).

2. **Independent Two-Person Grants:** Require an enabled `HUMAN` approver (`POST /v1/grants/decisions`) who is distinct from the target recipient, followed by a distinct membership manager (`POST /v1/memberships`) who consumes the single-use `grant_decision_id` atomically.

3. **Human Accountability Guard:** Restrict ownership eligibility, advisory initiation, objective reviews, and learning closures exclusively to `HUMAN` principals, while preventing removal of the final active membership administrator in an environment.

4. **Short-Lived Delegation Exchange:** Issue `30`-second audience-bound RS256 delegation JWTs via internal `/v1/delegations/exchange` (shielded from public ingress by `EDGE01`) and publish public verification keys at `/.well-known/jwks.json`.

5. **Database-Level Isolation:** Enforce PostgreSQL `FORCE ROW LEVEL SECURITY` (`V2__enable_rls.sql`) on tenant and membership tables alongside `EDGE01` OAuth2 JWT enforcement.

6. **Self-Serve Tenant Signup & Invitations (`V4__self_serve_signup_and_invites.sql`):** `IdentityController` exposes `POST /v1/tenants/signup` (creating a tenant alongside dual `SANDBOX` + `PRODUCTION` environments and admin membership) and operator invitation workflows (`GET/POST /v1/invites`, `POST /v1/invites/accept`, `POST /v1/invites/{inviteId}:revoke`).

7. **Isolated Environment Registry & Non-Prod Sandbox Reset (`SANDBOX` vs. `LIVE`):** Environments in `foundation.environment` isolate `DEV`/`STAGING`/`PREPROD` sandboxes (`production=false`) from `PRODUCTION`/`REGULATED` boundaries (`production=true`). Creating a new environment (`POST /v1/tenants/{tenantId}/environments`) allocates an empty workspace and clones active `HUMAN` principals + `owner.eligible` grants for seamless onboarding. Under OIDC (`PortalContextService`), `tenantId` and `actorId` remain claim-bound while session `environmentId` selections (`POST /api/context/environment`) take precedence over the token's default `environment_id` claim so operators can switch freely between `SANDBOX` and `LIVE` workspaces. Operational sandbox flushing (`POST /v1/environments/{environmentId}:flush` via `EDGE01` → `libs/uacrf-outbox` `SandboxFlushController`, surfaced via the single `/setup` **`Purge Sandbox`** action) is **disabled by default (`uacrf.sandbox.flush-enabled=false` across `EdgeProxyController`, `ProdSecurityGuard`, and Helm; set `true` only for local dev in `docker-compose.yml` and OCI `staging` compose)** and rejected (`403 PRODUCTION_FLUSH_FORBIDDEN`) against any `production=true` environment.
