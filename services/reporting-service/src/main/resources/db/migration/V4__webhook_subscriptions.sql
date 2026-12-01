-- Customer Webhook Subscription Self-Service (FR-UI-002)
CREATE TABLE reporting.webhook_subscription (
    webhook_id        UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL,
    environment_id    UUID NOT NULL,
    subscription_name TEXT NOT NULL,
    target_url        TEXT NOT NULL,
    event_types       TEXT NOT NULL,
    signing_secret_digest TEXT NOT NULL,
    enabled           BOOLEAN NOT NULL DEFAULT TRUE,
    last_delivery_status TEXT NOT NULL DEFAULT 'PENDING_TEST',
    last_tested_at    TIMESTAMPTZ,
    created_by        TEXT NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE reporting.webhook_subscription ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.webhook_subscription FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_policy ON reporting.webhook_subscription;
CREATE POLICY tenant_isolation_policy ON reporting.webhook_subscription
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

INSERT INTO reporting.webhook_subscription (
    webhook_id, tenant_id, environment_id, subscription_name, target_url, event_types,
    signing_secret_digest, enabled, last_delivery_status, created_by
) VALUES (
    '99941111-1111-7111-8111-111111111101',
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'PagerDuty & SIEM CloudEvents Sink',
    'https://events.northstar.example/uacrf/cloudevents',
    'uacrf.risk.state_changed,uacrf.recovery.completed,uacrf.evidence.sealed',
    'sha256:9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08',
    TRUE,
    'VERIFIED_CLOUDEVENTS_READY',
    'Maya Chen'
);
