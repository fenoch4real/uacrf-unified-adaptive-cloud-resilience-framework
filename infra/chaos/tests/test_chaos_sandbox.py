from __future__ import annotations

import json
import pytest

from run_sandbox import run_suite
from uacrf_chaos.probes import ensure_safe_target
from uacrf_chaos.profiles import CASE_STUDIES, get_case_study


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
