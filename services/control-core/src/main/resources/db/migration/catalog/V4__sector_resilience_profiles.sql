-- First-Class 5-Sector Resilience Profiles & Autonomy Ceilings (UACRF Paper Table 7 & Table 8)
CREATE TABLE catalog.sector_template (
    sector_code               TEXT PRIMARY KEY,
    display_name              TEXT NOT NULL,
    critical_outcome          TEXT NOT NULL,
    dominant_cross_layer_risk TEXT NOT NULL,
    governed_response_pattern TEXT NOT NULL,
    recommended_frameworks    TEXT NOT NULL,
    max_autonomy_level        INT NOT NULL CHECK (max_autonomy_level BETWEEN 0 AND 4),
    requires_dual_approval    BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE catalog.tenant_sector_profile (
    tenant_id                 UUID NOT NULL,
    environment_id            UUID NOT NULL,
    sector_code               TEXT NOT NULL REFERENCES catalog.sector_template(sector_code),
    max_autonomy_level        INT NOT NULL CHECK (max_autonomy_level BETWEEN 0 AND 4),
    requires_dual_approval    BOOLEAN NOT NULL DEFAULT TRUE,
    updated_by                TEXT NOT NULL,
    updated_at                TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, environment_id)
);

ALTER TABLE catalog.tenant_sector_profile ENABLE ROW LEVEL SECURITY;
ALTER TABLE catalog.tenant_sector_profile FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_sector_profile ON catalog.tenant_sector_profile;
CREATE POLICY tenant_isolation_sector_profile ON catalog.tenant_sector_profile
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL
           OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

INSERT INTO catalog.sector_template (
    sector_code, display_name, critical_outcome, dominant_cross_layer_risk,
    governed_response_pattern, recommended_frameworks, max_autonomy_level, requires_dual_approval
) VALUES
    ('FINANCIAL_SERVICES', 'Financial Services',
     'Transaction integrity and continuous settlement access',
     'Fraud, latency spikes, provider concentration, and payment contagion',
     'Isolate suspicious flows, preserve settlement functions, and require dual approval for irreversible transaction controls',
     'SOC 2,EU DORA,PCI DSS v4.0,UK PRA / FCA / NYDFS,ISO 27001',
     3, TRUE),
    ('HEALTHCARE', 'Healthcare Systems',
     'Patient safety and continuity of clinical information',
     'Ransomware, identity compromise, PHI leakage, and unsafe diagnostic model drift',
     'Maintain safe clinical fallback, scrub PHI pre-storage, and require clinical oversight for AI decision changes',
     'HIPAA,ISO 42001,ISO 27001,NIST AI RMF / EU AI Act,SOC 2',
     2, TRUE),
    ('GOVERNMENT', 'Government Infrastructure',
     'Continuity, digital sovereignty, and trusted citizen services',
     'Identity failure, supply-chain compromise, regional disruption, and policy drift',
     'Activate continuity tiers, preserve essential public functions, and seal OSCAL/WORM authority records',
     'FedRAMP,NIST SSDF / SLSA,ISO 27001,ISO 22301,SOC 2',
     2, TRUE),
    ('TELECOMMUNICATIONS', 'Telecommunications',
     'Low-latency connectivity and regional service availability',
     'Edge-node failure, K8s/mesh orchestration error, and cascading virtualized overload',
     'Reroute traffic within bounded blast radius, isolate degraded workloads, and protect priority channels',
     'EU NIS2 / NERC CIP,ISO 27001,ISO 22301,SOC 2',
     3, TRUE),
    ('ENERGY_INDUSTRIAL', 'Energy & Industrial Systems',
     'Safe and continuous cyber-physical operational support',
     'IT/OT boundary exposure, telemetry staleness, and unsafe automated actuation',
     'Fail closed on stale telemetry, segment affected cloud domains, and enforce mandatory human approval for boundary actions',
     'EU NIS2 / NERC CIP,ISO 27001,ISO 22301,NIST SSDF / SLSA',
     2, TRUE),
    ('GENERAL_ENTERPRISE', 'General Enterprise Cloud',
     'Continuous customer journey availability and auditability',
     'Cross-layer deployment regressions, shared cloud dependencies, and silent telemetry blind spots',
     'Prove multi-cloud path independence, gate changes in OPA, and auto-revert via 8-layer probe verification',
     'SOC 2,ISO 27001,GDPR / CCPA,ISO 42001',
     3, TRUE);

INSERT INTO catalog.tenant_sector_profile (
    tenant_id, environment_id, sector_code, max_autonomy_level, requires_dual_approval, updated_by
) VALUES (
    '11111111-1111-7111-8111-111111111111',
    '22222222-2222-7222-8222-222222222222',
    'FINANCIAL_SERVICES',
    3,
    TRUE,
    'system-seed'
);
