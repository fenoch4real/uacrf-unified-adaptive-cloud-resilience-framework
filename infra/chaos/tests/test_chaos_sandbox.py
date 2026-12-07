from __future__ import annotations

import json
import pytest

from fastapi.testclient import TestClient

from run_sandbox import run_suite
from uacrf_chaos.probes import ensure_safe_target
from uacrf_chaos.profiles import CASE_STUDIES, get_case_study
from uacrf_chaos.target_server import app


def test_interactive_workbench_ui_and_scorecard_routes() -> None:
    client = TestClient(app)
    home = client.get("/")
    assert home.status_code == 200
    assert "UACRF Chaos Sandbox Workbench" in home.text
    assert "How Backend Mode" in home.text
    assert "if (lockCount > 0) setControlsLocked(true)" in home.text
    assert "if (busyCount > 0) setControlsLocked(true)" not in home.text

    score = client.get("/admin/scorecard")
    assert score.status_code == 200
    assert "results" in score.json()

    wb = client.get("/admin/workbench-state")
    assert wb.status_code == 200
    wb_json = wb.json()
    assert wb_json["mode"] == "standalone"
    assert len(wb_json["gates"]) == 6
    delta_gate = next(g for g in wb_json["gates"] if g["name"] == "Mid-Approval Delta Guard")
    assert "val-plan-" in delta_gate["detail"] and "comp-failover-" in delta_gate["detail"]
    ai_gate = next(g for g in wb_json["gates"] if g["name"] == "AI Safety & Drift Guard")
    assert "3-Role" in ai_gate["detail"]

    bad_mode = client.post("/admin/target-mode", json={"mode": "invalid"})
    assert bad_mode.status_code == 400

    live_mode = client.post("/admin/target-mode", json={"mode": "live", "liveEdgeUrl": "http://127.0.0.1:8080"})
    assert live_mode.status_code == 200
    assert live_mode.json()["mode"] == "live"

    # Reset back to standalone for subsequent suite checks
    standalone = client.post("/admin/target-mode", json={"mode": "standalone"})
    assert standalone.status_code == 200
    assert standalone.json()["mode"] == "standalone"

    spoof = client.post("/admin/security-probe", json={"kind": "spoof"})
    assert spoof.status_code == 200
    assert spoof.json()["httpCode"] == 401

    prompt = client.post("/admin/security-probe", json={"kind": "prompt"})
    assert prompt.status_code == 200
    assert prompt.json()["httpCode"] == 422

    coordinated = client.post("/admin/security-probe", json={"kind": "coordinated"})
    assert coordinated.status_code == 200
    assert coordinated.json()["httpCode"] == 200
    assert coordinated.json()["outcome"] == "CRITIC_DISSENT_PRESERVED"


def test_case_study_profiles_and_unsafe_host_guard() -> None:
    assert set(CASE_STUDIES.keys()) == {"northstar", "aws-retail", "gcp-boutique", "azure-store"}
    for key in CASE_STUDIES:
        profile = get_case_study(key)
        assert len(profile.services) >= 3
        assert len(profile.shared_fate_traps) >= 2

    assert ensure_safe_target("http://127.0.0.1:8490/") == "http://127.0.0.1:8490"
    with pytest.raises(ValueError, match="UNSAFE_CHAOS_TARGET"):
        ensure_safe_target("https://prod-customer-api.example.com")


def test_all_10_chaos_toolkit_experiments_execute_and_pass(tmp_path) -> None:
    summary = run_suite(case_study="all", out_dir=tmp_path)
    assert summary["totalExperiments"] == 10
    assert summary["passedExperiments"] == 10
    assert summary["failedExperiments"] == 0
    assert summary["overallPassed"] is True

    for item in summary["results"]:
        assert item["status"] == "completed"
        assert item["beforeSteadyStateMet"] is True
        assert item["afterSteadyStateMet"] is True
        assert item["passed"] is True

    assert (tmp_path / "scorecard.json").exists()
    assert (tmp_path / "scorecard.md").exists()
    assert (tmp_path / "scorecard.html").exists()

    parsed = json.loads((tmp_path / "scorecard.json").read_text(encoding="utf-8"))
    assert len(parsed["results"]) == 10
