from __future__ import annotations

import json
import pytest

from fastapi.testclient import TestClient

from run_sandbox import run_suite
from uacrf_chaos.actions import inject_dns_fault
from uacrf_chaos.probes import ensure_safe_target
from uacrf_chaos.profiles import CASE_STUDIES, TERRAFORM_PROFILES, build_sample_edges, get_case_study, profile_nodes
from uacrf_chaos.target_server import _is_simulator_catalog_service, app


def test_interactive_workbench_ui_and_scorecard_routes() -> None:
    client = TestClient(app)
    home = client.get("/")
    assert home.status_code == 200
    assert "UACRF Chaos Sandbox Workbench" in home.text
    assert "How Backend Mode" in home.text
    assert "if (lockCount > 0) setControlsLocked(true)" in home.text
    assert "if (busyCount > 0) setControlsLocked(true)" not in home.text
    assert 'id="tfGrid"' in home.text
    assert 'id="applyCustomTopoBtn"' in home.text
    assert "Purge UACRF Workspace" in home.text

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

    blocked_prod = client.post("/admin/target-mode", json={"environmentKind": "production"})
    assert blocked_prod.status_code == 400
    assert "Nonproduction/Staging only" in blocked_prod.json()["detail"]

    with pytest.raises(ValueError, match="NONPROD_ONLY_GUARD"):
        inject_dns_fault(active=True, environment_kind="production")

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

    target_bind = client.post(
        "/admin/target-mode",
        json={"targetServiceCanonicalId": "urn:uacrf:svc:checkout", "targetServiceName": "Checkout Live"},
    )
    assert target_bind.status_code == 200
    assert target_bind.json()["targetServiceCanonicalId"] == "urn:uacrf:svc:checkout"
    assert client.get("/admin/workbench-state").json()["resolvedTargetCanonicalId"] == "urn:uacrf:svc:checkout"

    conn_auth = client.post("/admin/faults", json={"updates": {"collector_auth_failed": True}})
    assert conn_auth.status_code == 200
    s05_auth = client.get("/sandbox/uacrf/s05/evaluate")
    assert s05_auth.status_code == 200
    assert s05_auth.json()["riskState"] == "UNKNOWN"
    assert s05_auth.json()["triggeredRule"] == "CONN-AUTH-001"
    client.post("/admin/reset")

    blindspot = client.post("/admin/faults", json={"updates": {"partial_cloud_blindspot": True}})
    assert blindspot.status_code == 200
    s05_blind = client.get("/sandbox/uacrf/s05/evaluate")
    assert s05_blind.status_code == 200
    assert s05_blind.json()["riskState"] == "ELEVATED"
    assert s05_blind.json()["triggeredRule"] == "CONN-BLIND-001"
    client.post("/admin/reset")

    oci_select = client.post("/case-study/select", json={"case_study": "oci-cloud"})
    assert oci_select.status_code == 200
    assert client.get("/admin/workbench-state").json()["targetServiceCanonicalId"] is None
    assert _is_simulator_catalog_service({"description": "Simulated cloud case study (rds)"}) is True
    assert _is_simulator_catalog_service({"description": "AWS Retail microservice simulated by Chaos Workbench"}) is True
    assert _is_simulator_catalog_service({"description": "Production orders API discovered from AWS EKS"}) is False
    client.post("/admin/reset")


def test_case_study_profiles_and_unsafe_host_guard() -> None:
    assert set(CASE_STUDIES.keys()) == {"northstar", "aws-retail", "gcp-boutique", "azure-store", "oci-cloud"}
    for key in CASE_STUDIES:
        profile = get_case_study(key)
        assert len(profile.services) >= 3
        assert len(profile.shared_fate_traps) >= 2

    assert ensure_safe_target("http://127.0.0.1:8490/") == "http://127.0.0.1:8490"
    with pytest.raises(ValueError, match="UNSAFE_CHAOS_TARGET"):
        ensure_safe_target("https://prod-customer-api.example.com")


def test_all_12_chaos_toolkit_experiments_execute_and_pass(tmp_path) -> None:
    summary = run_suite(case_study="all", out_dir=tmp_path)
    assert summary["totalExperiments"] == 12
    assert summary["passedExperiments"] == 12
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
    assert len(parsed["results"]) == 12


def test_terraform_profiles_and_custom_spof_configurator() -> None:
    assert "tf-lab-all" in TERRAFORM_PROFILES
    tf_all = get_case_study("tf-lab-all")
    assert len(profile_nodes(tf_all)) == 19
    assert len(build_sample_edges(tf_all)) >= 19

    client = TestClient(app)
    client.post("/admin/target-mode", json={"mode": "standalone"})
    client.post("/admin/reset")

    tf_list = client.get("/terraform-profiles")
    assert tf_list.status_code == 200
    assert {p["key"] for p in tf_list.json()} == set(TERRAFORM_PROFILES.keys())

    # Custom Terraform config with shared SPOFs -> standalone P5 NOT_INDEPENDENT
    res_spof = client.post(
        "/admin/custom-terraform",
        json={
            "aws": True,
            "gcp": True,
            "azure": False,
            "oci": False,
            "k8sDb": True,
            "sharedKms": True,
            "sharedIdp": False,
            "sharedDns": False,
            "initialSliPct": 94.5,
            "pushToLive": False,
        },
    )
    assert res_spof.status_code == 200
    assert res_spof.json()["profile"]["cloudProvider"] == "MULTI_CLOUD"
    p5_shared = client.get("/sandbox/uacrf/s07/path-independence")
    assert p5_shared.status_code == 200
    assert p5_shared.json()["pathIndependenceStatus"] == "NOT_INDEPENDENT"
    assert client.get("/admin/workbench-state").json()["sliPct"] == 94.5

    # Disable all shared SPOFs + healthy SLI -> P5 flips to INDEPENDENT
    res_clean = client.post(
        "/admin/custom-terraform",
        json={
            "aws": True,
            "gcp": True,
            "azure": True,
            "oci": True,
            "k8sDb": True,
            "sharedKms": False,
            "sharedIdp": False,
            "sharedDns": False,
            "initialSliPct": 99.8,
            "pushToLive": False,
        },
    )
    assert res_clean.status_code == 200
    p5_ind = client.get("/sandbox/uacrf/s07/path-independence")
    assert p5_ind.status_code == 200
    assert p5_ind.json()["pathIndependenceStatus"] == "INDEPENDENT"
    assert client.get("/admin/workbench-state").json()["sliPct"] == 99.8

    client.post("/admin/reset")


def test_live_telemetry_simulator_surfaces_and_nonprod_guard() -> None:
    client = TestClient(app)
    client.post("/admin/target-mode", json={"mode": "standalone"})
    client.post("/admin/reset")

    status = client.get("/admin/telemetry-sim")
    assert status.status_code == 200
    assert status.json()["enabled"] is False
    assert status.json()["lastStatus"] == "IDLE"

    # Emit standalone preview tick across all 12 UACRF surface keys
    tick = client.post("/admin/telemetry-sim/tick")
    assert tick.status_code == 200
    tj = tick.json()
    assert tj["tickCount"] >= 1
    assert tj["lastStatus"] == "SIMULATED_STANDALONE"
    for expected_key in ("otel", "prometheus", "datadog", "pagerduty", "traversal", "correlation", "inventory", "s05Control"):
        assert expected_key in tj["surfaceResults"]
        assert tj["surfaceResults"][expected_key]["ok"] is True

    # Toggle brownout scenario & telemetry blackout pause check
    cfg = client.post(
        "/admin/telemetry-sim",
        json={"scenario": "brownout_saturation", "provenanceMode": "CHAOS_SIMULATED_TAGGED", "intervalSeconds": 5},
    )
    assert cfg.status_code == 200
    assert cfg.json()["scenario"] == "brownout_saturation"
    assert cfg.json()["provenanceMode"] == "CHAOS_SIMULATED_TAGGED"
    assert cfg.json()["intervalSeconds"] == 5

    client.post("/admin/faults", json={"updates": {"telemetry_blackout": True}})
    blackout_tick = client.post("/admin/telemetry-sim/tick")
    assert blackout_tick.status_code == 200
    assert blackout_tick.json()["lastStatus"] == "BLACKOUT_PAUSED"

    # Dashboard HTML exposes favicon, /help link, telemetry simulator toggle & all surface labels, and blackout preserves topology
    home = client.get("/")
    assert 'rel="icon"' in home.text
    assert 'id="chaosHelpBtn"' in home.text
    assert 'id="chaosHelpDrawer"' in home.text
    assert "All 12 UACRF Surfaces" in home.text
    assert "NONPROD_ONLY_GUARD" in home.text
    assert 'href="http://127.0.0.1:8080/help"' in home.text
    assert ':3000/guide' not in home.text
    assert 'id="telemetrySimPanel"' in home.text
    assert 'id="simToggleBtn"' in home.text
    assert "OpenTelemetry OTLP" in home.text
    assert "Traversal AI-SRE" in home.text
    assert '{ id: "blackout", label: "Telemetry Blackout", study: null' in home.text

    # tf-lab-all reports exact nodeCount=19 and Standalone Failover Path Proof reflects shared traps
    tf_list = {p["key"]: p for p in client.get("/terraform-profiles").json()}
    assert tf_list["tf-lab-all"]["nodeCount"] == 19
    client.post("/case-study/select", json={"case_study": "tf-lab-all"})
    tf_wb = client.get("/admin/workbench-state").json()
    p5_gate = next(g for g in tf_wb["gates"] if g["name"] == "Failover Path Proof")
    assert p5_gate["status"] == "NOT INDEPENDENT"

    client.post("/admin/reset")
