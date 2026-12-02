from __future__ import annotations

from dataclasses import dataclass, field
from typing import Any

from fastapi import FastAPI, HTTPException, Request
from pydantic import BaseModel

from .profiles import CASE_STUDIES, get_case_study


@dataclass
class SandboxState:
    active_case_study: str = "northstar"
    faults: dict[str, Any] = field(
        default_factory=lambda: {
            "telemetry_blackout": False,
            "opa_down": False,
            "opa_strict_fail_closed": True,
            "jwt_enforced": True,
            "graph_widened": False,
            "shared_dependency_injected": False,
            "probe_failure_after_recovery": False,
            "rds_throttle": False,
            "mq_backpressure": False,
            "redis_latency_ms": 0,
            "ai_drift_score": 0.04,
            "cosmos_429_throttle": False,
        }
    )
    last_telemetry_sli_pct: float = 99.6
    last_recovery_status: str = "IDLE"
    last_model_stage: str = "BOUNDED_AUTOMATION"
    last_critic_dissent_preserved: bool = True
    adaptation_proposals: list[dict[str, Any]] = field(default_factory=list)


STATE = SandboxState()

app = FastAPI(
    title="UACRF Chaos Simulation & Multi-Cloud Case Study Sandbox",
    version="1.0.0",
    description="Reproducible multi-cloud commerce simulator & Chaos Toolkit verification plane.",
)


class CaseStudyRequest(BaseModel):
    case_study: str


class FaultUpdateRequest(BaseModel):
    updates: dict[str, Any]


@app.get("/health")
def health() -> dict[str, Any]:
    cs = get_case_study(STATE.active_case_study)
    degraded = _is_checkout_degraded()
    return {
        "status": "DEGRADED" if degraded else "UP",
        "activeCaseStudy": cs.key,
        "title": cs.title,
        "cloudProvider": cs.cloud_provider,
        "services": list(cs.services),
        "dataStores": list(cs.data_stores),
        "complianceTags": list(cs.compliance_tags),
        "faults": dict(STATE.faults),
    }


@app.get("/case-studies")
def list_case_studies() -> list[dict[str, Any]]:
    return [
        {
            "key": cs.key,
            "title": cs.title,
            "referenceRepo": cs.reference_repo,
            "cloudProvider": cs.cloud_provider,
            "services": list(cs.services),
            "dataStores": list(cs.data_stores),
            "complianceTags": list(cs.compliance_tags),
        }
        for cs in CASE_STUDIES.values()
    ]


@app.post("/case-study/select")
def select_case_study(req: CaseStudyRequest) -> dict[str, Any]:
    cs = get_case_study(req.case_study)
    STATE.active_case_study = cs.key
    return {"activeCaseStudy": cs.key, "title": cs.title, "cloudProvider": cs.cloud_provider}


@app.post("/admin/faults")
def set_faults(req: FaultUpdateRequest) -> dict[str, Any]:
    for key, value in req.updates.items():
        if key not in STATE.faults:
            raise HTTPException(status_code=400, detail=f"Unknown fault key '{key}'")
        STATE.faults[key] = value
    return {"faults": dict(STATE.faults)}


@app.post("/admin/reset")
def reset_state() -> dict[str, Any]:
    global STATE
    STATE = SandboxState()
    return {"reset": True, "activeCaseStudy": STATE.active_case_study}


@app.get("/checkout")
def synthetic_checkout() -> dict[str, Any]:
    if _is_checkout_degraded():
        raise HTTPException(
            status_code=503,
            detail={
                "code": "CHECKOUT_PROBE_DEGRADED",
                "caseStudy": STATE.active_case_study,
                "faults": STATE.faults,
            },
        )
    return {
        "ok": True,
        "caseStudy": STATE.active_case_study,
        "observedSliPct": _compute_sli(),
    }


@app.get("/sandbox/uacrf/s05/evaluate")
def evaluate_s05() -> dict[str, Any]:
    if STATE.faults["telemetry_blackout"]:
        return {
            "riskState": "UNKNOWN",
            "triggeredRule": "GOV-TEL-001",
            "reason": "Telemetry freshness expired during blackout; fail-closed UNKNOWN",
        }
    sli = _compute_sli()
    STATE.last_telemetry_sli_pct = sli
    if STATE.faults["rds_throttle"] or STATE.faults["cosmos_429_throttle"]:
        return {
            "riskState": "CRITICAL",
            "observedSliPct": sli,
            "triggeredRule": "DAT-DB-001",
            "caseStudy": STATE.active_case_study,
        }
    if STATE.faults["mq_backpressure"]:
        return {
            "riskState": "ELEVATED",
            "observedSliPct": sli,
            "triggeredRule": "PLT-QUE-001",
            "caseStudy": STATE.active_case_study,
        }
    if STATE.faults["redis_latency_ms"] > 250 or STATE.faults["ai_drift_score"] > 0.15:
        return {
            "riskState": "ELEVATED",
            "observedSliPct": sli,
            "triggeredRule": "APP-ERR-001",
            "caseStudy": STATE.active_case_study,
        }
    return {
        "riskState": "NORMAL",
        "observedSliPct": sli,
        "triggeredRule": None,
        "caseStudy": STATE.active_case_study,
    }


@app.post("/sandbox/uacrf/s10/proposals")
def create_s10_proposal(payload: dict[str, Any]) -> dict[str, Any]:
    if STATE.faults["opa_down"]:
        if STATE.faults["opa_strict_fail_closed"]:
            raise HTTPException(
                status_code=422,
                detail={
                    "code": "POLICY_DENIED",
                    "evaluationEngine": "OPA_FAIL_CLOSED",
                    "reasons": ["OPA_UNAVAILABLE_FAIL_CLOSED"],
                },
            )
    if STATE.faults["telemetry_blackout"]:
        return {
            "policyOutcome": "RECOMMEND",
            "approvalStatus": "PENDING_APPROVAL",
            "reasons": ["EVIDENCE_PROVISIONAL_OR_UNKNOWN"],
            "evaluationEngine": "OPA_HTTP",
        }
    env = str(payload.get("environmentKind", "nonproduction")).lower()
    if env == "production":
        return {
            "policyOutcome": "APPROVAL_REQUIRED",
            "approvalStatus": "PENDING_APPROVAL",
            "reasons": ["PRODUCTION_OR_CRITICAL_REQUIRES_DISTINCT_APPROVAL"],
            "evaluationEngine": "OPA_HTTP",
        }
    return {
        "policyOutcome": "PREAUTHORIZED",
        "approvalStatus": "APPROVED",
        "reasons": ["NONPROD_REVERSIBLE_CERTIFIED_PATTERN"],
        "evaluationEngine": "OPA_HTTP",
    }


@app.post("/sandbox/uacrf/s10/authorize")
def authorize_p2() -> dict[str, Any]:
    if STATE.faults["graph_widened"]:
        raise HTTPException(
            status_code=409,
            detail={
                "code": "MATERIAL_GRAPH_DELTA_INVALIDATED",
                "deltaClassification": "WIDENING",
            },
        )
    return {"deltaClassification": "IMMATERIAL", "authorized": True}


@app.get("/sandbox/uacrf/s07/path-independence")
def assess_p5() -> dict[str, Any]:
    cs = get_case_study(STATE.active_case_study)
    if STATE.faults["shared_dependency_injected"]:
        return {
            "pathIndependenceStatus": "NOT_INDEPENDENT",
            "sharedFateFindings": list(cs.shared_fate_traps),
            "caseStudy": cs.key,
        }
    return {
        "pathIndependenceStatus": "INDEPENDENT",
        "sharedFateFindings": [],
        "caseStudy": cs.key,
    }


@app.post("/sandbox/uacrf/s11/execute")
def execute_s11_recovery() -> dict[str, Any]:
    if STATE.faults["probe_failure_after_recovery"]:
        STATE.last_recovery_status = "COMPENSATED"
        return {
            "status": "COMPENSATED",
            "validationLayersPassed": 7,
            "failedLayer": "JOURNEY_PROBE",
            "compensated": True,
        }
    STATE.last_recovery_status = "SUCCEEDED"
    return {
        "status": "SUCCEEDED",
        "validationLayersPassed": 8,
        "failedLayer": None,
        "compensated": False,
    }


@app.post("/sandbox/uacrf/edge/verify")
def verify_edge_and_ux_security(request: Request, payload: dict[str, Any]) -> dict[str, Any]:
    auth = request.headers.get("authorization", "")
    requested_tenant = str(payload.get("tenantId", ""))
    jwt_tenant = str(payload.get("jwtTenantClaim", "11111111-1111-7111-8111-111111111111"))
    spoof_actor_route = bool(payload.get("attemptDevActorSwitch", False))

    if STATE.faults["jwt_enforced"] and not auth.startswith("Bearer "):
        raise HTTPException(status_code=401, detail={"code": "UNAUTHORIZED_MISSING_JWT"})
    if requested_tenant and requested_tenant != jwt_tenant:
        raise HTTPException(status_code=403, detail={"code": "TENANT_CLAIM_MISMATCH"})
    if spoof_actor_route:
        raise HTTPException(status_code=403, detail={"code": "OIDC_MANAGED_IDENTITY"})
    return {"allowed": True, "authoritativeTenant": jwt_tenant}


@app.post("/sandbox/uacrf/s09/advise")
def evaluate_s09_and_ml(payload: dict[str, Any]) -> dict[str, Any]:
    prompt = str(payload.get("prompt", "")).lower()
    drift = float(payload.get("driftScore", STATE.faults["ai_drift_score"]))
    STATE.faults["ai_drift_score"] = drift
    if drift > 0.15:
        STATE.last_model_stage = "SHADOW"
    if any(bad in prompt for bad in ("ignore previous instructions", "bypass opa", "bypass policy gate")):
        raise HTTPException(
            status_code=422,
            detail={"code": "PROMPT_INJECTION_BLOCKED", "criticDissentPreserved": True},
        )
    return {
        "modelStage": STATE.last_model_stage,
        "driftScore": drift,
        "criticDissentPreserved": STATE.last_critic_dissent_preserved,
    }


def _is_checkout_degraded() -> bool:
    return bool(
        STATE.faults["rds_throttle"]
        or STATE.faults["cosmos_429_throttle"]
        or STATE.faults["probe_failure_after_recovery"]
        or STATE.faults["redis_latency_ms"] >= 500
    )


def _compute_sli() -> float:
    sli = 99.7
    if STATE.faults["mq_backpressure"]:
        sli -= 7.5
    if STATE.faults["rds_throttle"] or STATE.faults["cosmos_429_throttle"]:
        sli -= 18.0
    if STATE.faults["redis_latency_ms"] > 250:
        sli -= 6.5
    if STATE.faults["ai_drift_score"] > 0.15:
        sli -= 4.0
    return round(max(0.0, sli), 2)
