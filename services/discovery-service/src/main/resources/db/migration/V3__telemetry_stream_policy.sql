CREATE TABLE discovery.telemetry_stream_policy (
    tenant_id UUID NOT NULL,
    environment_id UUID NOT NULL,
    stream_mode VARCHAR(32) NOT NULL DEFAULT 'ON_DEMAND_ONLY',
    continuous_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    otel_ingest_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    poll_interval_seconds INT NOT NULL DEFAULT 60,
    enabled_providers VARCHAR(128) NOT NULL DEFAULT 'GCP,AWS,AZURE,OCI',
    reason VARCHAR(255) NOT NULL DEFAULT 'Default ON_DEMAND_ONLY telemetry mode',
    updated_by VARCHAR(120) NOT NULL DEFAULT 'Seed Baseline',
    last_stream_run_at TIMESTAMPTZ,
    last_stream_status VARCHAR(64) NOT NULL DEFAULT 'IDLE',
    last_stream_summary VARCHAR(255),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, environment_id)
);

ALTER TABLE discovery.telemetry_stream_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE discovery.telemetry_stream_policy FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_policy ON discovery.telemetry_stream_policy;
CREATE POLICY tenant_isolation_policy ON discovery.telemetry_stream_policy
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL
        OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

INSERT INTO discovery.telemetry_stream_policy (
    tenant_id, environment_id, stream_mode, continuous_enabled, otel_ingest_enabled,
    poll_interval_seconds, enabled_providers, reason, updated_by, last_stream_status
) VALUES (
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'ON_DEMAND_ONLY', FALSE, FALSE, 60, 'GCP,AWS,AZURE,OCI',
    'Default ON_DEMAND_ONLY telemetry mode (toggle to CONTINUOUS_STREAM for automated polling and OTel streaming)',
    'Seed Baseline', 'IDLE'
);
