-- Channel formats for ChatOps (Slack/Teams), PagerDuty Events v2, Jira/ServiceNow tickets,
-- and On-Call / Active-Incident Chaos Freeze state (S14 Ecosystem Integrations).

ALTER TABLE reporting.webhook_subscription
    ADD COLUMN IF NOT EXISTS channel_type TEXT NOT NULL DEFAULT 'CLOUDEVENTS'
        CHECK (channel_type IN ('CLOUDEVENTS', 'SLACK_BLOCKS', 'TEAMS_CARD', 'PAGERDUTY_V2', 'JIRA_ISSUE', 'SERVICENOW_INCIDENT'));

CREATE TABLE reporting.oncall_freeze_state (
    state_id              UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    environment_id        UUID NOT NULL,
    provider              TEXT NOT NULL DEFAULT 'PAGERDUTY',
    freeze_active         BOOLEAN NOT NULL DEFAULT FALSE,
    active_incident_ref   TEXT,
    oncall_primary_email  TEXT NOT NULL DEFAULT 'oncall@northstar-payments.example',
    reason                TEXT NOT NULL DEFAULT 'No active P1 incident or change freeze',
    updated_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (tenant_id, environment_id)
);

ALTER TABLE reporting.oncall_freeze_state ENABLE ROW LEVEL SECURITY;
ALTER TABLE reporting.oncall_freeze_state FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_policy ON reporting.oncall_freeze_state;
CREATE POLICY tenant_isolation_policy ON reporting.oncall_freeze_state
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

INSERT INTO reporting.oncall_freeze_state (
    state_id, tenant_id, environment_id, provider, freeze_active, active_incident_ref, oncall_primary_email, reason
) VALUES (
    '99981111-1111-7111-8111-111111111101',
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'PAGERDUTY',
    FALSE,
    NULL,
    'sre-primary@northstar-payments.example',
    'Scheduled baseline drills open; no active P1 incident.'
) ON CONFLICT DO NOTHING;
