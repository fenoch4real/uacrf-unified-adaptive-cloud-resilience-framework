from __future__ import annotations

import importlib.util
from pathlib import Path
import shutil
import sys

SCRIPT_PATH = Path(__file__).resolve().parents[1] / "verify_docs_alignment.py"
SPEC = importlib.util.spec_from_file_location("verify_docs_alignment", SCRIPT_PATH)
assert SPEC and SPEC.loader
MOD = importlib.util.module_from_spec(SPEC)
sys.modules["verify_docs_alignment"] = MOD
SPEC.loader.exec_module(MOD)


def test_real_repository_passes_deep_docs_audit():
    errors = MOD.audit_repository(MOD.ROOT)
    assert errors == [], f"Unexpected alignment audit failures: {errors}"


def test_audit_catches_retired_sql_and_broken_links(tmp_path: Path):
    """Copy lean docs + contracts + source trees into tmp_path and inject regressions."""
    ignore = shutil.ignore_patterns(
        "target", "node_modules", ".git", ".venv", ".ci-venv", "uacrf-website", "__pycache__"
    )
    for rel_dir in [
        "docs",
        "contracts",
        "libs",
        "services",
        "policies",
        ".github",
        "infra/postgres",
        "infra/chaos",
        "infra/helm",
        "infra/keycloak",
        "infra/otel",
        "infra/e2e",
        "infra/k8s",
        "infra/scripts",
        "infra/terraform",
        "services/ml-trainer",
    ]:
        src_dir = MOD.ROOT / rel_dir
        if src_dir.exists():
            shutil.copytree(src_dir, tmp_path / rel_dir, ignore=ignore, dirs_exist_ok=True)
    for rel_file in ["README.md", "pom.xml", "LICENSE"]:
        if (MOD.ROOT / rel_file).exists():
            shutil.copy2(MOD.ROOT / rel_file, tmp_path / rel_file)

    # Fresh CI checkout omits gitignored uacrf-website/, gtm-playbook/, private-docs/
    assert MOD.audit_repository(tmp_path) == []

    # Inject a non-existent migration citation and a broken markdown link
    readme = tmp_path / "README.md"
    readme.write_text(
        readme.read_text(encoding="utf-8")
        + "\nSee `V99__ghost_migration.sql` and [Missing](docs/DOES_NOT_EXIST.md).\n",
        encoding="utf-8",
    )

    errors = MOD.audit_repository(tmp_path)
    joined = "\n".join(errors)
    assert "V99__ghost_migration.sql" in joined
    assert "docs/DOES_NOT_EXIST.md" in joined


def test_optional_gitignored_evidence_paths_only_checked_when_present(tmp_path: Path):
    assert MOD._resolve_evidence_token(tmp_path, "gtm-playbook/index.html", []) is None
    assert MOD._resolve_evidence_token(tmp_path, "uacrf-website/src/app/", []) is None

    (tmp_path / "gtm-playbook").mkdir()
    err = MOD._resolve_evidence_token(tmp_path, "gtm-playbook/index.html", [])
    assert err == "missing evidence path 'gtm-playbook/index.html'"
    (tmp_path / "gtm-playbook/index.html").write_text("ok", encoding="utf-8")
    assert MOD._resolve_evidence_token(tmp_path, "gtm-playbook/index.html", []) is None
