-- Seed distinct-approver owner.eligible grants & memberships for bootstrap HUMAN principals in Nonproduction Lab
INSERT INTO foundation.grant_decision (
    grant_decision_id, tenant_id, environment_id, target_principal_id, capability,
    service_scope, approver_principal_id, decision, rationale, expires_at, consumed_at
)
VALUES
    (
        '44444444-4444-7444-8444-444444444401',
        '11111111-1111-7111-8111-111111111111',
        '22222222-2222-7222-8222-222222222222',
        '33333333-3333-7333-8333-333333333303',
        'owner.eligible',
        'GLOBAL',
        '33333333-3333-7333-8333-333333333302',
        'APPROVE',
        'Bootstrap distinct owner eligibility for Maya Chen',
        now() + interval '365 days',
        now()
    ),
    (
        '44444444-4444-7444-8444-444444444402',
        '11111111-1111-7111-8111-111111111111',
        '22222222-2222-7222-8222-222222222222',
        '33333333-3333-7333-8333-333333333304',
        'owner.eligible',
        'GLOBAL',
        '33333333-3333-7333-8333-333333333301',
        'APPROVE',
        'Bootstrap distinct owner eligibility for Daniel Reed',
        now() + interval '365 days',
        now()
    )
ON CONFLICT (grant_decision_id) DO NOTHING;

INSERT INTO foundation.membership (
    membership_id, tenant_id, environment_id, principal_id, capability,
    service_scope, grant_decision_id, granted_by_principal_id, expires_at
)
VALUES
    (
        '55555555-5555-7555-8555-555555555501',
        '11111111-1111-7111-8111-111111111111',
        '22222222-2222-7222-8222-222222222222',
        '33333333-3333-7333-8333-333333333303',
        'owner.eligible',
        'GLOBAL',
        '44444444-4444-7444-8444-444444444401',
        '33333333-3333-7333-8333-333333333302',
        now() + interval '365 days'
    ),
    (
        '55555555-5555-7555-8555-555555555502',
        '11111111-1111-7111-8111-111111111111',
        '22222222-2222-7222-8222-222222222222',
        '33333333-3333-7333-8333-333333333304',
        'owner.eligible',
        'GLOBAL',
        '44444444-4444-7444-8444-444444444402',
        '33333333-3333-7333-8333-333333333301',
        now() + interval '365 days'
    )
ON CONFLICT DO NOTHING;
