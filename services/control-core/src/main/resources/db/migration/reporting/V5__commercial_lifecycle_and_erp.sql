-- Commercial Engagement, Onboarding RACI, QVR Lifecycle, ERP Margin P&L & Webhook Delivery Ledger
-- Covers FR-PRD-002, FR-PRD-006, FR-PRD-008, FR-PRD-010, FR-UI-002

CREATE TABLE reporting.commercial_engagement (
    engagement_id          UUID PRIMARY KEY,
    tenant_id              UUID NOT NULL,
    environment_id         UUID NOT NULL,
    account_name           TEXT NOT NULL,
    target_segment         TEXT NOT NULL,
    buyer_name             TEXT NOT NULL,
    champion_name          TEXT NOT NULL,
    funded_problem         TEXT NOT NULL,
    critical_journey_name  TEXT NOT NULL,
    current_tools          TEXT NOT NULL,
    security_blockers      TEXT NOT NULL,
    raci_owner             TEXT NOT NULL,
    raci_dependency        TEXT NOT NULL,
    raci_access            TEXT NOT NULL,
    raci_evidence          TEXT NOT NULL,
    raci_validation        TEXT NOT NULL,
    raci_approval          TEXT NOT NULL,
    onboarding_stage       TEXT NOT NULL CHECK (onboarding_stage IN ('QUALIFIED', 'ONBOARDING', 'ACTIVE', 'QVR_SCHEDULED', 'RENEWAL_REVIEW', 'OFFBOARDED')),
    qvr_next_date          DATE,
    renewal_date           DATE,
    labor_hours            NUMERIC NOT NULL DEFAULT 0,
    labor_cost_usd         NUMERIC NOT NULL DEFAULT 0,
    partner_cost_usd       NUMERIC NOT NULL DEFAULT 0,
    contracted_revenue_usd NUMERIC NOT NULL DEFAULT 0,
    net_margin_usd         NUMERIC NOT NULL DEFAULT 0,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE reporting.webhook_delivery_log (
    delivery_id       UUID PRIMARY KEY,
    webhook_id        UUID NOT NULL REFERENCES reporting.webhook_subscription(webhook_id) ON DELETE CASCADE,
    tenant_id         UUID NOT NULL,
    environment_id    UUID NOT NULL,
    event_type        TEXT NOT NULL,
    payload_sha256    TEXT NOT NULL,
    signature_header  TEXT NOT NULL,
    delivery_mode     TEXT NOT NULL CHECK (delivery_mode IN ('HTTP_DELIVERED', 'DRY_RUN_SIGNED', 'FAILED_BACKOFF', 'PAUSED_SKIPPED')),
    http_status       INTEGER NOT NULL,
    response_note     TEXT,
    delivered_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

DO $$
DECLARE
    tbl text;
BEGIN
    FOREACH tbl IN ARRAY ARRAY['reporting.commercial_engagement', 'reporting.webhook_delivery_log']
    LOOP
        EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', tbl);
        EXECUTE format('ALTER TABLE %s FORCE ROW LEVEL SECURITY', tbl);
        EXECUTE format('DROP POLICY IF EXISTS tenant_isolation_policy ON %s', tbl);
        EXECUTE format(
            'CREATE POLICY tenant_isolation_policy ON %s USING (NULLIF(current_setting(''app.tenant_id'', true), '''') IS NULL OR tenant_id = NULLIF(current_setting(''app.tenant_id'', true), '''')::uuid)',
            tbl
        );
    END LOOP;
END $$;

INSERT INTO reporting.commercial_engagement (
    engagement_id, tenant_id, environment_id, account_name, target_segment, buyer_name, champion_name,
    funded_problem, critical_journey_name, current_tools, security_blockers,
    raci_owner, raci_dependency, raci_access, raci_evidence, raci_validation, raci_approval,
    onboarding_stage, qvr_next_date, renewal_date,
    labor_hours, labor_cost_usd, partner_cost_usd, contracted_revenue_usd, net_margin_usd
) VALUES (
    '99951111-1111-7111-8111-111111111101',
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'Northstar Payments Inc.',
    'Regulated Financial & Commerce',
    'Elena Vance (VP Platform)',
    'Maya Chen (Service Owner)',
    'Cross-cloud checkout rollback risk & audit trail fragmentation',
    'Place Order',
    'Datadog, PagerDuty, Terraform, GCP/AWS/Azure/OCI',
    'Cleared via S04 WORM + S01 RLS',
    'Maya Chen',
    'Daniel Reed',
    'IAM Security Desk',
    'Luis Romero',
    'Reliability SRE',
    'Elena Vance',
    'QVR_SCHEDULED',
    CURRENT_DATE + 45,
    CURRENT_DATE + 320,
    42.0,
    6300.00,
    1800.00,
    48000.00,
    39900.00
);
