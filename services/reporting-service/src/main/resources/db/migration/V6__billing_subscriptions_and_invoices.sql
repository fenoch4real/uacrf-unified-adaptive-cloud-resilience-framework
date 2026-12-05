-- Commercial Self-Serve Subscriptions, Automated Invoicing, Stripe Checkout & ERP Sync Ledger
-- Completes FR-ONB-001 (self-serve billing/plan), FR-PRD-005, FR-PRD-010 & NFR-COM-001.

CREATE TABLE reporting.billing_subscription (
    subscription_id      UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL,
    environment_id       UUID NOT NULL,
    sku_code             TEXT NOT NULL CHECK (sku_code IN ('SKU-ASSESS', 'SKU-CONTROL', 'SKU-EVIDENCE', 'SKU-RECOVER', 'SKU-ADAPTIVE')),
    edition_code         TEXT NOT NULL CHECK (edition_code IN ('ED-SAAS-MT', 'ED-SAAS-DED', 'ED-CUST-CLOUD', 'ED-REG-BOUNDARY')),
    billing_cycle        TEXT NOT NULL CHECK (billing_cycle IN ('DIAGNOSTIC_14D', 'MONTHLY', 'ANNUAL')),
    plan_status          TEXT NOT NULL CHECK (plan_status IN ('TRIAL', 'ACTIVE', 'PAST_DUE', 'CANCELED')),
    base_price_usd       NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    billing_email        TEXT NOT NULL,
    stripe_customer_id   TEXT,
    stripe_subscription_id TEXT,
    auto_erp_sync        BOOLEAN NOT NULL DEFAULT FALSE,
    current_period_start TIMESTAMPTZ NOT NULL DEFAULT now(),
    current_period_end   TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '30 days'),
    updated_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, environment_id)
);

CREATE TABLE reporting.billing_invoice (
    invoice_id           UUID PRIMARY KEY,
    tenant_id            UUID NOT NULL,
    environment_id       UUID NOT NULL,
    subscription_id      UUID NOT NULL REFERENCES reporting.billing_subscription(subscription_id),
    invoice_number       TEXT NOT NULL UNIQUE,
    invoice_status       TEXT NOT NULL CHECK (invoice_status IN ('DRAFT', 'OPEN', 'PAID', 'VOID')),
    subtotal_usd         NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    metered_overage_usd  NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    total_usd            NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    currency             TEXT NOT NULL DEFAULT 'USD',
    line_items_json      JSONB NOT NULL,
    checkout_url         TEXT,
    stripe_session_id    TEXT,
    stripe_payment_intent_id TEXT,
    erp_sync_status      TEXT NOT NULL DEFAULT 'PENDING' CHECK (erp_sync_status IN ('PENDING', 'DRY_RUN_LOGGED', 'PUSHED', 'FAILED')),
    erp_synced_at        TIMESTAMPTZ,
    issued_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    due_at               TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '14 days'),
    paid_at              TIMESTAMPTZ,
    payload_sha256       TEXT NOT NULL
);

DO $$
DECLARE
    tbl text;
BEGIN
    FOREACH tbl IN ARRAY ARRAY['reporting.billing_subscription', 'reporting.billing_invoice']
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

INSERT INTO reporting.billing_subscription (
    subscription_id, tenant_id, environment_id, sku_code, edition_code, billing_cycle,
    plan_status, base_price_usd, billing_email, stripe_customer_id, auto_erp_sync
) VALUES (
    '99961111-1111-7111-8111-111111111101',
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'SKU-CONTROL',
    'ED-CUST-CLOUD',
    'ANNUAL',
    'ACTIVE',
    4000.00,
    'finance@northstar-payments.example',
    'cus_sandbox_northstar',
    TRUE
) ON CONFLICT DO NOTHING;

INSERT INTO reporting.billing_invoice (
    invoice_id, tenant_id, environment_id, subscription_id, invoice_number,
    invoice_status, subtotal_usd, metered_overage_usd, total_usd, currency,
    line_items_json, checkout_url, stripe_session_id, erp_sync_status, payload_sha256
) VALUES (
    '99962222-2222-7222-8222-222222222201',
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    '99961111-1111-7111-8111-111111111101',
    'INV-2026-0001',
    'OPEN',
    4000.00,
    380.00,
    4380.00,
    'USD',
    '[{"description":"SKU-CONTROL (ED-CUST-CLOUD · ANNUAL Base)","quantity":1,"unit":"plan","unitPriceUsd":4000.00,"amountUsd":4000.00},{"description":"PROTECTED_SERVICE_ASSET (AWS)","quantity":12,"unit":"services","unitPriceUsd":25.00,"amountUsd":300.00},{"description":"PROTECTED_AGENT_WORKLOAD (GCP)","quantity":4,"unit":"agents","unitPriceUsd":20.00,"amountUsd":80.00}]'::jsonb,
    '/settings/billing',
    'cs_sandbox_seed_0001',
    'DRY_RUN_LOGGED',
    'sha256:seed-invoice-0001'
) ON CONFLICT DO NOTHING;
