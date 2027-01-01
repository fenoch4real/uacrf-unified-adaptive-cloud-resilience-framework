#!/usr/bin/env python3
"""Deep automated documentation, diagram, traceability, and UI consistency audit.

Derives architectural truth directly from the repository (pom.xml, Flyway SQL
migrations, Neo4jOntology.java, Spring controllers, React SPA routes, Chaos
experiments, and traceability manifests) and fails loudly on drift across
README.md, docs/**, OperatingLandscapeMap.tsx, and uacrf-website (when present).
"""

from __future__ import annotations

import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Iterable


ROOT = Path(__file__).resolve().parents[2]


def _read_text(path: Path) -> str:
    return path.read_text(encoding="utf-8")


def _strip_fenced_code_blocks(markdown_text: str) -> str:
    return re.sub(r"```.*?```", "", markdown_text, flags=re.DOTALL)


def _strip_inline_code(markdown_text: str) -> str:
    return re.sub(r"`[^`\n]+`", "", markdown_text)


def load_pom_modules(repo_root: Path) -> list[str]:
    """Return Maven child <module> paths declared in root pom.xml."""
    pom_path = repo_root / "pom.xml"
    tree = ET.parse(pom_path)
    root = tree.getroot()
    ns = {"m": "http://maven.apache.org/POM/4.0.0"}
    modules = [el.text.strip() for el in root.findall(".//m:modules/m:module", ns) if el.text]
    if not modules:
        modules = [el.text.strip() for el in root.findall(".//modules/module") if el.text]
    return modules


def load_postgres_databases(repo_root: Path) -> list[str]:
    """Extract CREATE DATABASE identifiers from infra/postgres/init-databases.sql."""
    sql = _read_text(repo_root / "infra/postgres/init-databases.sql")
    return re.findall(r"CREATE\s+DATABASE\s+([a-zA-Z0-9_]+)\s*;", sql, flags=re.IGNORECASE)


def load_modulith_schemas(repo_root: Path) -> list[tuple[str, str]]:
    """Extract (module, schema) pairs from ModularFlywayInitializer.java."""
    java = _read_text(
        repo_root / "services/control-core/src/main/java/io/uacrf/core/ModularFlywayInitializer.java"
    )
    return re.findall(r'new\s+ModuleMigration\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*\)', java)


def load_migration_filenames(repo_root: Path) -> set[str]:
    """Return all actual Flyway .sql filenames in source trees."""
    names: set[str] = set()
    for path in (repo_root / "services").rglob("*.sql"):
        if "target" in path.parts or "db/migration" not in path.as_posix():
            continue
        names.add(path.name)
    return names


def load_java_ontology(repo_root: Path) -> tuple[list[str], list[str]]:
    """Extract NodeLabel and RelationshipType enum entries from Neo4jOntology.java."""
    java = _read_text(
        repo_root / "libs/uacrf-contracts/src/main/java/io/uacrf/contracts/graph/Neo4jOntology.java"
    )

    def extract_enum(enum_name: str) -> list[str]:
        match = re.search(rf"public\s+enum\s+{enum_name}\s*\{{(.*?)\}}", java, flags=re.DOTALL)
        if not match:
            raise ValueError(f"Could not locate enum {enum_name} in Neo4jOntology.java")
        body = re.sub(r"//.*", "", match.group(1))
        return re.findall(r"\b([A-Za-z][A-Za-z0-9_]*)\b", body)

    return extract_enum("NodeLabel"), extract_enum("RelationshipType")


def load_sector_templates(repo_root: Path) -> list[tuple[str, int]]:
    """Extract (sector_code, max_autonomy_level) tuples from V4__sector_resilience_profiles.sql."""
    sql = _read_text(
        repo_root
        / "services/control-core/src/main/resources/db/migration/catalog/V4__sector_resilience_profiles.sql"
    )
    matches = re.findall(
        r"\(\s*'([A-Z_]+)'\s*,.*?,\s*([0-4])\s*,\s*(?:TRUE|FALSE)\s*\)",
        sql,
        flags=re.DOTALL | re.IGNORECASE,
    )
    return [(code, int(level)) for code, level in matches]


def load_spa_routes(repo_root: Path) -> list[str]:
    """Return concrete React Router paths declared in App.tsx (excluding '*')."""
    tsx = _read_text(repo_root / "services/edge-gateway/frontend/src/App.tsx")
    return [p for p in re.findall(r'<Route\s+path="([^"]+)"', tsx) if p != "*"]


def load_backend_http_routes(repo_root: Path) -> list[str]:
    """Collect normalized Spring @*Mapping endpoints across services/*/src/main/java."""
    routes: list[str] = []
    mapping_re = re.compile(
        r'@(?:Get|Post|Put|Delete|Patch|Request)Mapping\s*\((.*?)\)',
        flags=re.DOTALL,
    )
    class_req_re = re.compile(r'@RequestMapping\s*\(\s*"([^"]+)"\s*\)\s*(?:public\s+)?class\b')

    for java_file in (repo_root / "services").rglob("*.java"):
        if "src/main/java" not in java_file.as_posix():
            continue
        text = _read_text(java_file)
        if "@RestController" not in text and "@Controller" not in text:
            continue
        class_prefix_match = class_req_re.search(text)
        prefix = class_prefix_match.group(1).rstrip("/") if class_prefix_match else ""

        for m in mapping_re.finditer(text):
            raw_arg = m.group(1)
            # Skip class-level @RequestMapping already captured as prefix
            after = text[m.end() : m.end() + 40].lstrip()
            if after.startswith("public class") or after.startswith("class "):
                continue
            for literal in re.findall(r'"(/[^"]*)"', raw_arg):
                full = literal if literal.startswith(prefix) and prefix else f"{prefix}{literal}"
                routes.append(re.sub(r"\{[^}]+\}", "{id}", full))
    return routes


def load_chaos_experiments(repo_root: Path) -> list[str]:
    """Return sorted JSON experiment filenames in infra/chaos/experiments/."""
    exp_dir = repo_root / "infra/chaos/experiments"
    return sorted(p.name for p in exp_dir.glob("*.json"))


def load_chaos_case_studies(repo_root: Path) -> list[str]:
    """Extract CASE_STUDIES keys from infra/chaos/uacrf_chaos/profiles.py."""
    py = _read_text(repo_root / "infra/chaos/uacrf_chaos/profiles.py")
    block_match = re.search(
        r"CASE_STUDIES\s*:\s*dict\[str,\s*CaseStudyProfile\]\s*=\s*\{(.*?)\n\}",
        py,
        flags=re.DOTALL,
    )
    if not block_match:
        raise ValueError("Could not parse CASE_STUDIES in infra/chaos/uacrf_chaos/profiles.py")
    return re.findall(r'^\s*"([a-z0-9-]+)"\s*:\s*CaseStudyProfile\(', block_match.group(1), flags=re.MULTILINE)


def _route_exists(candidate: str, registered_routes: Iterable[str]) -> bool:
    """Match /v1/assessments/123 or /v1/sectors/profile against Spring routes."""
    norm = re.sub(r"\?.*$", "", candidate)
    norm = re.sub(r"\{[^}]+\}", "{id}", norm)
    for route in registered_routes:
        if route == norm:
            return True
        if route.endswith("/**") and norm.startswith(route[:-2]):
            return True
        pattern = "^" + re.sub(r"\\\{id\\\}", r"[^/]+", re.escape(route)) + "$"
        if re.match(pattern, norm):
            return True
    return False


OPTIONAL_GITIGNORED_ROOTS = ("uacrf-website/", "gtm-playbook/", "private-docs/")


def _resolve_evidence_token(repo_root: Path, token: str, spa_routes: list[str]) -> str | None:
    """Validate an evidence token (repo path, control-core/<mod>/<Class>, SPA route, or URL)."""
    if token.startswith(("http://", "https://")):
        return None
    if token.startswith("/"):
        if token in spa_routes:
            return None
        return f"unregistered SPA route '{token}'"
    for opt_prefix in OPTIONAL_GITIGNORED_ROOTS:
        if token.startswith(opt_prefix):
            if not (repo_root / opt_prefix.rstrip("/")).exists():
                return None
            break
    if token.startswith("control-core/"):
        sub = token[len("control-core/") :].strip("/")
        parts = [p for p in sub.split("/") if p]
        mod = parts[0]
        mod_dir = repo_root / "services/control-core/src/main/java/io/uacrf/core" / mod
        if not mod_dir.exists():
            return f"missing Modulith package '{token}'"
        if len(parts) == 1:
            return None
        target_name = parts[-1] if parts[-1].endswith(".java") else f"{parts[-1]}.java"
        if any(mod_dir.rglob(target_name)):
            return None
        return f"missing class/file '{token}'"
    target = (repo_root / token.rstrip("/")).resolve()
    if not target.exists():
        return f"missing evidence path '{token}'"
    return None


def _iter_doc_markdown_files(repo_root: Path) -> list[Path]:
    files = [repo_root / "README.md"]
    files.extend(sorted((repo_root / "docs").rglob("*.md")))
    return [p for p in files if p.exists()]


def audit_repository(repo_root: Path = ROOT) -> list[str]:
    """Run all structural, schema, UI, link, and cross-repo consistency checks.

    Returns a list of human-readable failure strings (empty when everything passes).
    """
    errors: list[str] = []

    # 1. Core architecture invariants
    pom_modules = load_pom_modules(repo_root)
    if len(pom_modules) != 8:
        errors.append(f"Expected 8 child modules in pom.xml, found {len(pom_modules)}: {pom_modules}")

    dbs = load_postgres_databases(repo_root)
    modulith_schemas = load_modulith_schemas(repo_root)
    real_migrations = load_migration_filenames(repo_root)
    spa_routes = load_spa_routes(repo_root)
    backend_routes = load_backend_http_routes(repo_root)

    # 2. Neo4j ontology parity
    cat = json.loads(_read_text(repo_root / "contracts/neo4j/ontology_catalog.json"))
    cat_labels = cat.get("nodeLabels", [])
    cat_rels = cat.get("relationshipTypes", [])
    java_labels, java_rels = load_java_ontology(repo_root)
    if cat_labels != java_labels:
        errors.append(
            f"Neo4j NodeLabel mismatch: ontology_catalog.json ({len(cat_labels)}) != Neo4jOntology.java ({len(java_labels)})"
        )
    if cat_rels != java_rels:
        errors.append(
            f"Neo4j RelationshipType mismatch: ontology_catalog.json ({len(cat_rels)}) != Neo4jOntology.java ({len(java_rels)})"
        )

    # 3. Markdown docs sweep: banned pre-Modulith / broken SQL refs / dead links
    retired_patterns = [
        (r"\buacrf_identity\b", "retired standalone DB uacrf_identity"),
        (r"\buacrf_catalog\b", "retired standalone DB uacrf_catalog"),
        (r"\buacrf_evidence\b", "retired standalone DB uacrf_evidence"),
        (r"\buacrf_graph\b", "retired standalone DB uacrf_graph"),
        (r"\buacrf_objectives\b", "retired standalone DB uacrf_objectives"),
        (r"\buacrf_policy\b", "retired standalone DB uacrf_policy"),
        (r"\buacrf_reporting\b", "retired standalone DB uacrf_reporting"),
        (r"\binfra/chaos/app\.py\b", "non-existent chaos file infra/chaos/app.py"),
        (r"/v1/recovery/execute\b", "non-existent endpoint /v1/recovery/execute"),
        (r"\b18 modules\b", "incorrect Maven module count '18 modules'"),
        (r"10 canonical resource families", "stale ontology phrasing '10 canonical resource families'"),
        (r"S04 Evidence Service\b", "pre-Modulith label 'S04 Evidence Service'"),
        (r"S07 Assessment Service\b", "pre-Modulith label 'S07 Assessment Service'"),
        (r"S08 Knowledge Service\b", "pre-Modulith label 'S08 Knowledge Service'"),
    ]

    md_files = _iter_doc_markdown_files(repo_root)
    for md_path in md_files:
        rel = md_path.relative_to(repo_root).as_posix()
        text = _read_text(md_path)

        for pattern, label in retired_patterns:
            if re.search(pattern, text):
                errors.append(f"{rel}: contains {label}")

        # Backticked explicit Flyway filename check (ignore wildcards like V1__init_*.sql)
        for sql_ref in re.findall(r"`(V\d+__[A-Za-z0-9_]+\.sql)`", text):
            if sql_ref not in real_migrations:
                errors.append(f"{rel}: cites non-existent Flyway migration `{sql_ref}`")

        # Markdown link check outside fenced code blocks and inline code spans
        link_scan = _strip_inline_code(_strip_fenced_code_blocks(text))
        for link_target in re.findall(r"\[[^\]]+\]\(([^)\s]+)\)", link_scan):
            if link_target.startswith(("http://", "https://", "mailto:", "conversation://", "#")):
                continue
            if "<" in link_target or ">" in link_target:
                continue
            file_part = link_target.split("#", 1)[0]
            if not file_part:
                continue
            resolved = (md_path.parent / file_part).resolve()
            if not resolved.exists():
                errors.append(f"{rel}: broken markdown link target `{link_target}`")

    # README specific invariants
    readme_text = _read_text(repo_root / "README.md")
    if re.search(r"sits out-of-band", readme_text, flags=re.IGNORECASE):
        errors.append("README.md: uses deprecated 'sits out-of-band' instead of 'sits independently'")

    # Training MinIO host port & javadoc route count check
    training_readme = _read_text(repo_root / "docs/training/README.md")
    if "9000" in training_readme and "9010" not in training_readme:
        errors.append("docs/training/README.md: MinIO host port should be 9010 (->4566), not 9000")

    for route_doc in [
        "docs/Platform-reference.md",
        "docs/javadoc/03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md",
        "docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md",
    ]:
        doc_text = _read_text(repo_root / route_doc)
        m = re.search(r"`(\d+)`\s+registered\s+(?:React\s+(?:Router|SPA)\s+)?routes", doc_text)
        if m and int(m.group(1)) != len(spa_routes):
            errors.append(f"{route_doc}: claims {m.group(1)} SPA routes, App.tsx defines {len(spa_routes)}")

    # Verify every SPA route in App.tsx has Quick Guide coverage in helpGuides.ts & MVC entry in PortalController.java
    help_guides_ts = _read_text(repo_root / "services/edge-gateway/frontend/src/lib/helpGuides.ts")
    portal_ctrl_java = _read_text(repo_root / "services/edge-gateway/src/main/java/io/uacrf/edge/portal/PortalController.java")
    for route in spa_routes:
        if f"'{route}':" not in help_guides_ts:
            errors.append(f"helpGuides.ts: missing Quick Guide entry for route '{route}'")
        mvc_route = re.sub(r":([A-Za-z0-9_]+)", r"{\1}", route)
        if f'"{mvc_route}"' not in portal_ctrl_java:
            errors.append(f"PortalController.java: missing SPA route mapping '{mvc_route}'")

    # 4. Control Plane OperatingLandscapeMap & PortalApiController alignment
    sectors = load_sector_templates(repo_root)
    landscape_tsx = _read_text(
        repo_root / "services/edge-gateway/frontend/src/components/OperatingLandscapeMap.tsx"
    )
    for code, _level in sectors:
        if code not in landscape_tsx:
            errors.append(f"OperatingLandscapeMap.tsx: missing seeded sector profile {code}")
    if "Out-of-Band Multi-Cloud Control Plane" in landscape_tsx:
        errors.append("OperatingLandscapeMap.tsx: still uses 'Out-of-Band Multi-Cloud Control Plane'")

    for route_to in re.findall(r"routeTo:\s*'([^']+)'", landscape_tsx):
        if route_to not in spa_routes:
            errors.append(f"OperatingLandscapeMap.tsx: inspector routeTo '{route_to}' missing in App.tsx")

    # Verify PortalApiController.buildOverview backend paths actually exist in controllers
    portal_java = _read_text(
        repo_root / "services/edge-gateway/src/main/java/io/uacrf/edge/portal/PortalApiController.java"
    )
    overview_match = re.search(r"buildOverview\(.*?\n    \}", portal_java, flags=re.DOTALL)
    if overview_match:
        for ep in re.findall(r'edge\.get(?:List|ObjectOrEmpty)\("(/v1/[^"]+)"', overview_match.group(0)):
            if not _route_exists(ep, backend_routes):
                errors.append(f"PortalApiController.buildOverview: calls '{ep}' not found in Java @*Mapping controllers")

    # Verify landscape SVG uses Independent + all 6 sector names
    svg_text = _read_text(repo_root / "docs/assets/uacrf-operating-landscape.svg")
    if "OUT-OF-BAND CONTROL PLANE" in svg_text:
        errors.append("docs/assets/uacrf-operating-landscape.svg: still contains 'OUT-OF-BAND'")
    for expected_label in [
        "Financial Services",
        "Healthcare",
        "Government",
        "Telecom",
        "Energy &amp; Industrial",
        "General Enterprise",
    ]:
        if expected_label not in svg_text:
            errors.append(f"docs/assets/uacrf-operating-landscape.svg: missing sector tile '{expected_label}'")

    # 5. Chaos experiments & JSON validity + traceability evidence paths
    experiments = load_chaos_experiments(repo_root)
    for exp_name in experiments:
        json.loads(_read_text(repo_root / "infra/chaos/experiments" / exp_name))

    case_studies = load_chaos_case_studies(repo_root)

    manifest = json.loads(_read_text(repo_root / "contracts/traceability/epics_and_stories.json"))
    for story in manifest.get("stories", []):
        ev = str(story.get("evidence", ""))
        for token in [part.strip() for part in ev.split(",") if part.strip()]:
            # Only validate path-like tokens (skip prose notes or wildcards)
            if " " in token or "*" in token or "(" in token or ")" in token:
                continue
            if "/" not in token:
                continue
            err = _resolve_evidence_token(repo_root, token, spa_routes)
            if err:
                errors.append(f"epics_and_stories.json ({story.get('id')}): {err}")

    # 6. Optional companion uacrf-website cross-repo verification (runs when checked out locally)
    website_dir = repo_root / "uacrf-website"
    if website_dir.exists():
        for svg_file in sorted((repo_root / "docs/assets").glob("*.svg")):
            mirror = website_dir / "public/images" / svg_file.name
            if not mirror.exists():
                errors.append(f"uacrf-website/public/images/{svg_file.name}: missing mirror of docs/assets/{svg_file.name}")
            elif hashlib.sha256(svg_file.read_bytes()).hexdigest() != hashlib.sha256(mirror.read_bytes()).hexdigest():
                errors.append(f"uacrf-website/public/images/{svg_file.name}: out of sync with docs/assets/{svg_file.name}")

        guide_tsx = _read_text(website_dir / "src/app/guide/page.tsx")
        if "12 isolated service databases" in guide_tsx:
            errors.append("uacrf-website/src/app/guide/page.tsx: says '12 isolated service databases' (should be 4 DBs / 12 schemas)")
        if "Policy Service" in guide_tsx:
            errors.append("uacrf-website/src/app/guide/page.tsx: references pre-Modulith 'Policy Service'")
        for study in case_studies:
            if f'"{study}"' not in guide_tsx:
                errors.append(f"uacrf-website/src/app/guide/page.tsx: missing chaos case study '{study}'")

        sim_tsx = _read_text(website_dir / "src/components/ChaosSandboxSimulator.tsx")
        for study in case_studies:
            if f'"{study}"' not in sim_tsx:
                errors.append(f"uacrf-website/src/components/ChaosSandboxSimulator.tsx: missing case study '{study}'")
        for exp_name in experiments:
            if exp_name not in sim_tsx:
                errors.append(f"uacrf-website/src/components/ChaosSandboxSimulator.tsx: scorecard missing experiment '{exp_name}'")
        exp_count_match = re.search(r"totalExperiments:\s*(\d+)", sim_tsx)
        if exp_count_match and int(exp_count_match.group(1)) != len(experiments):
            errors.append(
                f"uacrf-website/src/components/ChaosSandboxSimulator.tsx: totalExperiments={exp_count_match.group(1)} != {len(experiments)}"
            )

        gallery_tsx = _read_text(website_dir / "src/components/GuideLandscapeGallery.tsx")
        if "Policy Service runs with" in gallery_tsx:
            errors.append("uacrf-website/src/components/GuideLandscapeGallery.tsx: references pre-Modulith 'Policy Service'")

        web_landscape = _read_text(website_dir / "src/components/UacrfOperatingLandscape.tsx")
        if "Out-of-Band Multi-Cloud Control Plane" in web_landscape:
            errors.append("uacrf-website/src/components/UacrfOperatingLandscape.tsx: still uses 'Out-of-Band Multi-Cloud Control Plane'")
        if "10 canonical resource families" in web_landscape:
            errors.append("uacrf-website/src/components/UacrfOperatingLandscape.tsx: stale '10 canonical resource families'")

        s14_bridge = _read_text(website_dir / "src/lib/s14-bridge.ts")
        if "X-Dev-Tenant-Id" in s14_bridge:
            errors.append("uacrf-website/src/lib/s14-bridge.ts: still sends dropped X-Dev-Tenant-Id header")

    # 7. Optional local gtm-playbook cross-consistency verification (gitignored in main repo)
    gtm_dir = repo_root / "gtm-playbook"
    if gtm_dir.exists():
        gtm_img_dir = gtm_dir / "interactive/assets/images"
        for svg_file in sorted((repo_root / "docs/assets").glob("*.svg")):
            mirror = gtm_img_dir / svg_file.name
            if not mirror.exists():
                errors.append(f"gtm-playbook/interactive/assets/images/{svg_file.name}: missing mirror of docs/assets/{svg_file.name}")
            elif hashlib.sha256(svg_file.read_bytes()).hexdigest() != hashlib.sha256(mirror.read_bytes()).hexdigest():
                errors.append(f"gtm-playbook/interactive/assets/images/{svg_file.name}: out of sync with docs/assets/{svg_file.name}")

        for gtm_file in sorted(gtm_dir.rglob("*")):
            if not gtm_file.is_file() or gtm_file.suffix in {".svg", ".css"}:
                continue
            rel = gtm_file.relative_to(repo_root).as_posix()
            text = _read_text(gtm_file)
            for pattern, label in retired_patterns:
                if re.search(pattern, text):
                    errors.append(f"{rel}: contains {label}")
            if gtm_file.suffix == ".md":
                link_scan = _strip_inline_code(_strip_fenced_code_blocks(text))
                for tgt in re.findall(r"\[[^\]]+\]\(([^)\s]+)\)", link_scan):
                    if tgt.startswith(("http://", "https://", "mailto:", "#")) or "<" in tgt or ">" in tgt:
                        continue
                    file_part = tgt.split("#", 1)[0]
                    if file_part and not (gtm_file.parent / file_part).resolve().exists():
                        errors.append(f"{rel}: broken markdown link `{tgt}`")
            elif gtm_file.suffix == ".html":
                for tgt in re.findall(r'(?:href|src)="([^"#?]+)', text):
                    if tgt.startswith(("http://", "https://", "data:", "mailto:", "javascript:", "{", "${")):
                        continue
                    if not (gtm_file.parent / tgt).resolve().exists():
                        errors.append(f"{rel}: broken HTML asset/href `{tgt}`")

        training_js = _read_text(gtm_dir / "interactive/assets/training-data.js")
        if ":9000" in training_js:
            errors.append("gtm-playbook/interactive/assets/training-data.js: MinIO host port should be :9010, not :9000")

    # Sanity-check cross-variable consistency so nothing unused silently decays
    if len(dbs) != 4 or len(modulith_schemas) != 9:
        errors.append(
            f"Database/schema baseline changed unexpectedly: {len(dbs)} DBs ({dbs}), {len(modulith_schemas)} Modulith schemas"
        )

    return errors


def main() -> int:
    errors = audit_repository(ROOT)
    if errors:
        print(f"[DOCS-AUDIT] FAILED with {len(errors)} consistency issue(s):", file=sys.stderr)
        for idx, err in enumerate(errors, 1):
            print(f"  {idx}. {err}", file=sys.stderr)
        return 1

    print("[DOCS-AUDIT] PASSED: pom modules, DB schemas, Flyway SQL refs, Neo4j ontology, SPA routes,")
    print("             PortalApiController endpoints, Chaos experiments/profiles, markdown links,")
    print("             and traceability evidence paths are aligned.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
