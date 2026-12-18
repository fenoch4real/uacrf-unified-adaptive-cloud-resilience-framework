#!/usr/bin/env bash
set -euo pipefail

# Clean-Slate Configuration-Only Reset for UACRF
# Clears ALL sample, telemetry, catalog, graph, assessment, policy, recovery,
# advisory, and commercial operational data across Postgres & Neo4j while
# strictly preserving platform configuration, RBAC identity baselines, sector
# templates, and Flyway schema metadata.

PG_CONTAINER="${UACRF_POSTGRES_CONTAINER:-uacrf-postgres}"
PG_USER="${UACRF_DB_USER:-uacrf_admin}"
NEO4J_CONTAINER="${UACRF_NEO4J_CONTAINER:-uacrf-neo4j}"
NEO4J_USER="${UACRF_NEO4J_USER:-neo4j}"
NEO4J_PASS="${UACRF_NEO4J_PASSWORD:-uacrf_neo4j_dev}"

echo "[1/4] Clearing operational data in uacrf_core (keeping foundation.*, sector_template, tenant_sector_profile, billing config, and ML policy)..."
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_USER" -d uacrf_core <<'SQL'
TRUNCATE TABLE
  assessment.assessment_finding,
  assessment.decision_envelope,
  assessment.path_certification,
  assessment.resilience_assessment,
  assessment.outbox_event,
  catalog.agent_workload_version,
  catalog.agent_workload_profile,
  catalog.capability_asset,
  catalog.compute_placement,
  catalog.journey_capability,
  catalog.journey_impact_dimension,
  catalog.journey_impact_profile,
  catalog.journey_step,
  catalog.customer_journey,
  catalog.provider_resource_alias,
  catalog.shared_resource,
  catalog.service,
  catalog.audit_event,
  catalog.idempotency_record,
  catalog.outbox_event,
  evidence.ai_dependency_evidence,
  evidence.evidence_item,
  evidence.evidence_package,
  evidence.object_blob,
  evidence.outbox_event,
  graph.projected_edge,
  graph.projected_node,
  graph.graph_revision,
  graph.outbox_event,
  knowledge.adaptation_proposal,
  knowledge.ai_model_card,
  knowledge.knowledge_article,
  knowledge.learning_item,
  knowledge.ml_training_job,
  knowledge.resilience_experiment,
  knowledge.outbox_event,
  objectives.import_conflict,
  objectives.risk_evaluation,
  objectives.service_objective,
  objectives.outbox_event,
  policy.bounded_authorization,
  policy.break_glass_grant,
  policy.recovery_proposal,
  policy.outbox_event,
  reporting.assurance_room,
  reporting.billing_invoice,
  reporting.commercial_engagement,
  reporting.commercial_pilot,
  reporting.finops_allocation,
  reporting.metering_event,
  reporting.oncall_freeze_state,
  reporting.webhook_delivery_log,
  reporting.webhook_subscription,
  reporting.outbox_event
CASCADE;

-- Preserve canonical tenants, principals, grants, memberships, and Nonproduction/Production workspaces;
-- prune any ad-hoc test environments created during verification.
DELETE FROM foundation.membership
 WHERE environment_id NOT IN ('22222222-2222-7222-8222-222222222222', '22222222-2222-7222-8222-222222222223');
DELETE FROM foundation.grant_decision
 WHERE environment_id NOT IN ('22222222-2222-7222-8222-222222222222', '22222222-2222-7222-8222-222222222223');
DELETE FROM foundation.principal
 WHERE environment_id NOT IN ('22222222-2222-7222-8222-222222222222', '22222222-2222-7222-8222-222222222223');
DELETE FROM foundation.audit_event;
DELETE FROM foundation.idempotency_record;
DELETE FROM foundation.outbox_event;
DELETE FROM foundation.tenant_invite;
DELETE FROM foundation.environment
 WHERE environment_id NOT IN ('22222222-2222-7222-8222-222222222222', '22222222-2222-7222-8222-222222222223');
SQL

echo "[2/4] Clearing operational data in uacrf_discovery (keeping telemetry_stream_policy configuration)..."
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_USER" -d uacrf_discovery <<'SQL'
TRUNCATE TABLE
  discovery.collection_run,
  discovery.connector_connection,
  discovery.discovered_edge,
  discovery.telemetry_observation,
  integration.outbox_event
CASCADE;
SQL

echo "[3/4] Clearing operational data in uacrf_recovery & uacrf_advisory (keeping live_execution_policy & advisory_config)..."
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_USER" -d uacrf_recovery <<'SQL'
TRUNCATE TABLE
  recovery.consumed_nonce,
  recovery.kill_switch_state,
  recovery.recovery_execution,
  integration.outbox_event
CASCADE;
SQL
docker exec -i "$PG_CONTAINER" psql -v ON_ERROR_STOP=1 -U "$PG_USER" -d uacrf_advisory <<'SQL'
TRUNCATE TABLE
  advisory.advisory_finding,
  advisory.orchestration_event,
  advisory.orchestration_run,
  integration.outbox_event
CASCADE;
SQL

echo "[4/4] Clearing Neo4j operational topology nodes while keeping schema constraints..."
docker exec "$NEO4J_CONTAINER" cypher-shell -u "$NEO4J_USER" -p "$NEO4J_PASS" "MATCH (n) DETACH DELETE n;" >/dev/null

echo "Clean configuration-only baseline restored."
