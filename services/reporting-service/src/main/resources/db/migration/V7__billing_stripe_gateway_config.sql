-- Tenant/Environment Stripe Gateway Configuration (Test & Live keys, AES-256-GCM encrypted at rest)
-- Secrets are never returned via API responses; only masked hints and configured booleans are exposed.

CREATE TABLE reporting.billing_gateway_config (
    config_id                  UUID PRIMARY KEY,
    tenant_id                  UUID NOT NULL,
    environment_id             UUID NOT NULL,
    stripe_mode                TEXT NOT NULL DEFAULT 'SANDBOX_SIMULATION'
        CHECK (stripe_mode IN ('SANDBOX_SIMULATION', 'STRIPE_TEST', 'STRIPE_LIVE')),
    test_api_key_enc           TEXT,
    test_api_key_hint          TEXT,
    test_webhook_secret_enc    TEXT,
    test_webhook_secret_hint   TEXT,
    live_api_key_enc           TEXT,
    live_api_key_hint          TEXT,
    live_webhook_secret_enc    TEXT,
    live_webhook_secret_hint   TEXT,
    public_base_url            TEXT NOT NULL DEFAULT 'http://localhost:8081',
    updated_at                 TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, environment_id)
);

ALTER TABLE reporting.billing_gateway_config ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.billing_gateway_config FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_policy ON reporting.billing_gateway_config;
CREATE POLICY tenant_isolation_policy ON reporting.billing_gateway_config
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
