from __future__ import annotations

import importlib.util
from pathlib import Path
import sys

SCRIPT_PATH = Path(__file__).resolve().parents[1] / "sync-github-project.py"
SPEC = importlib.util.spec_from_file_location("sync_github_project", SCRIPT_PATH)
assert SPEC and SPEC.loader
MOD = importlib.util.module_from_spec(SPEC)
sys.modules["sync_github_project"] = MOD
SPEC.loader.exec_module(MOD)


def test_manifest_validates_and_covers_completed_and_pending():
    manifest = MOD.load_manifest(MOD.DEFAULT_MANIFEST)
    assert len(manifest["epics"]) == 10
    stories = manifest["stories"]
    assert len(stories) >= 35
    done = [s for s in stories if s["status"] == "DONE"]
    pending = [s for s in stories if s["status"] == "PENDING"]
    assert len(done) > 0 and len(pending) > 0
    for story in stories:
        assert story["area"] in MOD.LABEL_DEFINITIONS


def test_compute_sync_plan_is_idempotent_on_second_pass():
    manifest = MOD.load_manifest(MOD.DEFAULT_MANIFEST)
    first_plan = MOD.compute_sync_plan(manifest, {}, {}, {})
    assert len(first_plan["labels"]) == len(MOD.LABEL_DEFINITIONS)
    assert len(first_plan["milestones"]) == len(manifest["epics"])
    assert len(first_plan["issues"]) == len(manifest["stories"])

    existing_labels = {
        op["name"]: {"name": op["name"], "color": op["color"], "description": op["description"]}
        for op in first_plan["labels"]
    }
    existing_milestones = {
        op["title"]: {
            "number": idx + 1,
            "title": op["title"],
            "state": op["state"],
            "description": op["description"],
        }
        for idx, op in enumerate(first_plan["milestones"])
    }
    existing_issues = {
        op["storyId"]: {
            "number": idx + 1,
            "title": op["title"],
            "body": op["body"],
            "labels": [{"name": lbl} for lbl in op["labels"]],
            "milestone": {"title": op["epicTitle"]},
            "state": op["state"],
        }
        for idx, op in enumerate(first_plan["issues"])
    }

    second_plan = MOD.compute_sync_plan(
        manifest, existing_labels, existing_milestones, existing_issues
    )
    assert second_plan["labels"] == []
    assert second_plan["milestones"] == []
    assert second_plan["issues"] == []


def test_extract_story_id_prefers_marker_and_falls_back_to_title():
    assert MOD.extract_story_id({"body": "hello\n<!-- uacrf-story-id: US-04-02 -->\nworld"}) == "US-04-02"
    assert MOD.extract_story_id({"body": "", "title": "[US-08-01] Provision OCI"}) == "US-08-01"
    assert MOD.extract_story_id({"body": "misc", "title": "Unrelated bug"}) is None


def test_markdown_renderer_matches_manifest_counts():
    manifest = MOD.load_manifest(MOD.DEFAULT_MANIFEST)
    md = MOD.render_markdown(manifest)
    for epic in manifest["epics"]:
        assert epic["title"] in md
    for story in manifest["stories"]:
        assert story["id"] in md
