#!/usr/bin/env python3
"""
Idempotent UACRF Epics & User Stories -> GitHub Milestones, Issues & Projects v2 sync tool.

Usage:
  python3 infra/scripts/sync-github-project.py --render-md --dry-run
  python3 infra/scripts/sync-github-project.py --apply

Architecture & Idempotency:
  - Reads `contracts/traceability/epics_and_stories.json` as the single source of truth.
  - Uses GitHub GraphQL (`gh api graphql --input -`) for reading repository state, Labels,
    Issues, close/reopen mutations, Repository-linked Projects v2, custom fields, and
    board statuses (`Done` vs `Todo`).
  - Uses REST `/repos/{repo}/milestones` when REST core quota permits to create/update
    one Milestone per Epic (`EP-01` .. `EP-10`) and attaches `milestoneId` via GraphQL.
    If REST core quota is temporarily exhausted, Milestone sync is skipped safely while
    all GraphQL Labels, Issues, and Project v2 updates still succeed; re-running once REST
    quota resets converges Milestones cleanly with zero duplicates.
  - Matches Issues strictly by embedded `<!-- uacrf-story-id: US-XX-YY -->` marker
    (or `[US-XX-YY]` title prefix) so repeated runs never duplicate Issues or Project items.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Any

REPO_ROOT = Path(__file__).resolve().parents[2]
DEFAULT_MANIFEST = REPO_ROOT / "contracts" / "traceability" / "epics_and_stories.json"
DEFAULT_MARKDOWN = REPO_ROOT / "docs" / "traceability" / "EPICS_AND_USER_STORIES.md"
STORY_MARKER_RE = re.compile(r"<!--\s*uacrf-story-id:\s*([A-Z0-9-]+)\s*-->")
TITLE_PREFIX_RE = re.compile(r"^\[([A-Z0-9-]+)\]\s+")

LABEL_DEFINITIONS: dict[str, tuple[str, str]] = {
    "status:done": ("0e8a16", "Implemented and verified in repository/deployment"),
    "status:pending": ("d93f0b", "Pending external setup, live credentials, hardening, or roadmap execution"),
    "priority:p0": ("b60205", "Critical release / architectural priority"),
    "priority:p1": ("fbca04", "High functional or commercial priority"),
    "priority:p2": ("0075ca", "Medium / Horizon 1-2 roadmap priority"),
    "area:core": ("1d76db", "Spring Modulith control-core, Edge Gateway, Auth, and Ingestion"),
    "area:graph": ("5319e7", "Customer Journeys, Neo4j Ontology, and Terraform Plan Discovery"),
    "area:recovery": ("006b75", "Zero-Assumption Rules, P5 Certification, P2/P3 Gates, Temporal & P6 Validation"),
    "area:ai": ("7057ff", "Protected AI Agents, P7 Critic Dissent, Knowledge, and Shadow ML"),
    "area:ui": ("c5def5", "React 19 Operator Portal (UX01), Onboarding, and Accessibility"),
    "area:sandbox": ("f9d0c4", "Chaos Sandbox Workbench and Multi-Cloud Terraform Labs"),
    "area:commercial": ("bfd4f2", "Billing, Metering, Stripe, uacrf-website, and GTM Playbooks"),
    "area:infra": ("0e8a16", "OCI Deployment, GitHub Actions CI/CD, Helm, Secrets & Scale"),
    "area:compliance": ("0052cc", "RFC 8785 / WORM Proof, OSCAL 1.1.2, 13 Frameworks & Phase E4 Audits"),
    "area:pm": ("d4c5f9", "Documentation, Diagrams, Traceability & GitHub Project Sync"),
}


def resolve_gh_binary(explicit: str | None = None) -> str:
    """Resolve `gh` CLI binary without requiring PATH edits."""
    candidates = [
        explicit,
        os.environ.get("GH_BIN"),
        str(Path.home() / ".local" / "bin" / "gh"),
        "/opt/homebrew/bin/gh",
        shutil.which("gh"),
    ]
    for candidate in candidates:
        if candidate and Path(candidate).is_file() and os.access(candidate, os.X_OK):
            return candidate
    raise FileNotFoundError(
        "GitHub CLI `gh` not found in ~/.local/bin/gh, /opt/homebrew/bin/gh, or PATH."
    )


def format_issue_title(story: dict[str, Any]) -> str:
    return f"[{story['id']}] {story['title']}"


def format_issue_body(story: dict[str, Any], epic: dict[str, Any]) -> str:
    ac_lines = "\n".join(
        f"- [{'x' if story['status'] == 'DONE' else ' '}] {item}"
        for item in story["acceptanceCriteria"]
    )
    trace = ", ".join(f"`{t}`" for t in story.get("traceability", [])) or "_None_"
    status_badge = "Completed" if story["status"] == "DONE" else "Pending"
    return (
        f"<!-- uacrf-story-id: {story['id']} -->\n"
        f"**Epic:** {epic['title']} (`{epic['id']}`)  \n"
        f"**Workstream:** {epic['workstream']}  \n"
        f"**Persona:** {story['persona']}  \n"
        f"**Priority:** {story['priority']}  \n"
        f"**Status:** {status_badge}  \n"
        f"**Traceability:** {trace}\n\n"
        f"### User Story\n"
        f"{story['story']}\n\n"
        f"### Acceptance Criteria\n"
        f"{ac_lines}\n\n"
        f"### Evidence / Notes\n"
        f"`{story.get('evidence', 'Tracked in UACRF backlog manifest')}`\n"
    )


def desired_labels(story: dict[str, Any]) -> list[str]:
    status_label = "status:done" if story["status"] == "DONE" else "status:pending"
    priority_label = f"priority:{story['priority'].lower()}"
    return sorted({status_label, priority_label, story["area"]})


def extract_story_id(issue: dict[str, Any]) -> str | None:
    body = issue.get("body") or ""
    match = STORY_MARKER_RE.search(body)
    if match:
        return match.group(1)
    title = issue.get("title") or ""
    prefix = TITLE_PREFIX_RE.match(title)
    return prefix.group(1) if prefix else None


def load_manifest(path: Path) -> dict[str, Any]:
    with path.open("r", encoding="utf-8") as handle:
        data = json.load(handle)
    epic_ids = {epic["id"] for epic in data["epics"]}
    seen_story_ids: set[str] = set()
    for story in data["stories"]:
        sid = story["id"]
        if sid in seen_story_ids:
            raise ValueError(f"Duplicate story id in manifest: {sid}")
        seen_story_ids.add(sid)
        if story["epic"] not in epic_ids:
            raise ValueError(f"Story {sid} references unknown epic {story['epic']}")
        if story["status"] not in {"DONE", "PENDING"}:
            raise ValueError(f"Story {sid} has invalid status {story['status']}")
    return data


def _extract_label_names(issue: dict[str, Any]) -> list[str]:
    labels_obj = issue.get("labels", [])
    if isinstance(labels_obj, dict) and "nodes" in labels_obj:
        return sorted(lbl["name"] for lbl in labels_obj["nodes"])
    return sorted(lbl["name"] for lbl in labels_obj)


def compute_sync_plan(
    manifest: dict[str, Any],
    existing_labels: dict[str, dict[str, Any]],
    existing_milestones: dict[str, dict[str, Any]],
    existing_issues_by_story_id: dict[str, dict[str, Any]],
    *,
    include_milestones: bool = True,
) -> dict[str, Any]:
    """Pure diff planner used both by --dry-run and unit tests."""
    epics_by_id = {e["id"]: e for e in manifest["epics"]}
    stories_by_epic: dict[str, list[dict[str, Any]]] = {e["id"]: [] for e in manifest["epics"]}
    for story in manifest["stories"]:
        stories_by_epic[story["epic"]].append(story)

    label_ops: list[dict[str, str]] = []
    for name, (color, description) in sorted(LABEL_DEFINITIONS.items()):
        current = existing_labels.get(name)
        if not current:
            label_ops.append({"action": "create", "name": name, "color": color, "description": description})
        elif (current.get("color", "").lower() != color.lower()) or (current.get("description") != description):
            label_ops.append({"action": "update", "id": current.get("id", ""), "name": name, "color": color, "description": description})

    milestone_ops: list[dict[str, Any]] = []
    if include_milestones:
        for epic in manifest["epics"]:
            epic_stories = stories_by_epic[epic["id"]]
            done_count = sum(1 for s in epic_stories if s["status"] == "DONE")
            total_count = len(epic_stories)
            desired_state = "closed" if total_count > 0 and done_count == total_count else "open"
            desired_desc = f"{epic['description']} ({done_count}/{total_count} stories completed)"
            current = existing_milestones.get(epic["title"])
            if not current:
                milestone_ops.append({
                    "action": "create",
                    "epicId": epic["id"],
                    "title": epic["title"],
                    "state": desired_state,
                    "description": desired_desc,
                })
            elif (current.get("state") or "").lower() != desired_state or current.get("description") != desired_desc:
                milestone_ops.append({
                    "action": "update",
                    "epicId": epic["id"],
                    "number": current["number"],
                    "title": epic["title"],
                    "state": desired_state,
                    "description": desired_desc,
                })

    issue_ops: list[dict[str, Any]] = []
    for story in manifest["stories"]:
        epic = epics_by_id[story["epic"]]
        title = format_issue_title(story)
        body = format_issue_body(story, epic)
        labels = desired_labels(story)
        desired_state = "closed" if story["status"] == "DONE" else "open"
        current = existing_issues_by_story_id.get(story["id"])
        if not current:
            issue_ops.append({
                "action": "create",
                "storyId": story["id"],
                "epicTitle": epic["title"],
                "title": title,
                "body": body,
                "labels": labels,
                "state": desired_state,
                "story": story,
                "epic": epic,
            })
        else:
            current_labels = _extract_label_names(current)
            current_milestone = (current.get("milestone") or {}).get("title")
            current_state = (current.get("state") or "").lower()
            milestone_differs = include_milestones and (current_milestone != epic["title"])
            needs_update = (
                current.get("title") != title
                or (current.get("body") or "").strip() != body.strip()
                or current_labels != labels
                or milestone_differs
                or current_state != desired_state
            )
            if needs_update:
                issue_ops.append({
                    "action": "update",
                    "storyId": story["id"],
                    "id": current.get("id"),
                    "number": current["number"],
                    "epicTitle": epic["title"],
                    "title": title,
                    "body": body,
                    "labels": labels,
                    "state": desired_state,
                    "currentState": current_state,
                    "story": story,
                    "epic": epic,
                })

    return {
        "labels": label_ops,
        "milestones": milestone_ops,
        "issues": issue_ops,
        "summary": {
            "totalEpics": len(manifest["epics"]),
            "totalStories": len(manifest["stories"]),
            "doneStories": sum(1 for s in manifest["stories"] if s["status"] == "DONE"),
            "pendingStories": sum(1 for s in manifest["stories"] if s["status"] == "PENDING"),
        },
    }


def run_gh(gh_bin: str, args: list[str], *, input_data: str | None = None, check: bool = True) -> str:
    proc = subprocess.run(
        [gh_bin, *args],
        input=input_data,
        text=True,
        capture_output=True,
    )
    if check and proc.returncode != 0:
        raise RuntimeError(f"gh {' '.join(args)} failed ({proc.returncode}): {proc.stderr.strip()}")
    return proc.stdout


def gh_graphql(gh_bin: str, query: str, variables: dict[str, Any] | None = None) -> dict[str, Any]:
    payload = {"query": query, "variables": variables or {}}
    raw = run_gh(gh_bin, ["api", "graphql", "--input", "-"], input_data=json.dumps(payload))
    parsed = json.loads(raw)
    if parsed.get("errors"):
        raise RuntimeError(f"GitHub GraphQL error: {json.dumps(parsed['errors'])}")
    return parsed["data"]


def gh_api_json(
    gh_bin: str, endpoint: str, *, method: str = "GET", fields: dict[str, Any] | None = None
) -> Any:
    args = ["api", endpoint, "--method", method]
    if fields is not None:
        args.extend(["--input", "-"])
        raw = run_gh(gh_bin, args, input_data=json.dumps(fields))
    else:
        raw = run_gh(gh_bin, args)
    return json.loads(raw) if raw.strip() else {}


def ensure_auth_scopes(gh_bin: str) -> None:
    proc = subprocess.run([gh_bin, "auth", "status"], text=True, capture_output=True)
    combined = (proc.stdout or "") + "\n" + (proc.stderr or "")
    if proc.returncode != 0:
        raise RuntimeError(
            "GitHub CLI is not authenticated. Run:\n"
            f"  {gh_bin} auth login -h github.com -p https -s project,repo"
        )
    if "project" not in combined:
        print(
            "Warning: `project` scope was not detected in `gh auth status`. "
            f"If Projects v2 operations fail, run: {gh_bin} auth refresh -h github.com -s project,repo",
            file=sys.stderr,
        )


def check_rest_quota(gh_bin: str) -> tuple[int, int]:
    data = gh_api_json(gh_bin, "/rate_limit")
    core = data.get("resources", {}).get("core", {})
    return int(core.get("remaining", 0)), int(core.get("reset", 0))


def fetch_existing_github_state(
    gh_bin: str, repo: str
) -> tuple[str, dict[str, dict[str, Any]], dict[str, dict[str, Any]], dict[str, dict[str, Any]]]:
    owner, name = repo.split("/", 1)
    query = """
    query($owner: String!, $name: String!, $issuesCursor: String) {
      repository(owner: $owner, name: $name) {
        id
        labels(first: 100) {
          nodes { id name color description }
        }
        milestones(first: 50, states: [OPEN, CLOSED]) {
          nodes { id number title state description }
        }
        issues(first: 100, after: $issuesCursor, states: [OPEN, CLOSED]) {
          pageInfo { hasNextPage endCursor }
          nodes {
            id
            number
            title
            body
            state
            url
            milestone { id number title state }
            labels(first: 20) { nodes { id name } }
          }
        }
      }
    }
    """
    existing_labels: dict[str, dict[str, Any]] = {}
    existing_milestones: dict[str, dict[str, Any]] = {}
    existing_issues: dict[str, dict[str, Any]] = {}
    repo_id = ""
    cursor: str | None = None

    while True:
        data = gh_graphql(gh_bin, query, {"owner": owner, "name": name, "issuesCursor": cursor})
        repo_obj = data["repository"]
        repo_id = repo_obj["id"]
        if not existing_labels:
            existing_labels = {lbl["name"]: lbl for lbl in repo_obj["labels"]["nodes"]}
        if not existing_milestones:
            existing_milestones = {ms["title"]: ms for ms in repo_obj["milestones"]["nodes"]}
        issues_conn = repo_obj["issues"]
        for issue in issues_conn["nodes"]:
            sid = extract_story_id(issue)
            if sid:
                existing_issues[sid] = issue
        if not issues_conn["pageInfo"]["hasNextPage"]:
            break
        cursor = issues_conn["pageInfo"]["endCursor"]

    return repo_id, existing_labels, existing_milestones, existing_issues


def ensure_project_v2(
    gh_bin: str, owner: str, repo_id: str, project_title: str, explicit_number: int | None = None
) -> dict[str, Any]:
    raw = run_gh(gh_bin, ["project", "list", "--owner", owner, "--limit", "50", "--format", "json"])
    projects = json.loads(raw).get("projects", [])
    selected: dict[str, Any] | None = None
    if explicit_number is not None:
        for proj in projects:
            if int(proj.get("number", -1)) == explicit_number:
                selected = proj
                break
        if not selected:
            raise ValueError(f"GitHub Project #{explicit_number} not found under owner {owner}")
    else:
        for proj in projects:
            if proj.get("title") == project_title:
                selected = proj
                break

    if not selected:
        created = run_gh(gh_bin, ["project", "create", "--owner", owner, "--title", project_title, "--format", "json"])
        selected = json.loads(created)

    # Link project to the repository so it shows directly in the repository's Projects tab
    try:
        gh_graphql(
            gh_bin,
            """
            mutation($projectId: ID!, $repositoryId: ID!) {
              linkProjectV2ToRepository(input: {projectId: $projectId, repositoryId: $repositoryId}) {
                repository { id }
              }
            }
            """,
            {"projectId": selected["id"], "repositoryId": repo_id},
        )
    except RuntimeError as exc:
        if "already linked" not in str(exc).lower():
            print(f"Note: linkProjectV2ToRepository skipped: {exc}", file=sys.stderr)

    return selected


def ensure_project_fields(
    gh_bin: str, owner: str, project_number: int, epic_ids: list[str]
) -> dict[str, dict[str, Any]]:
    raw = run_gh(gh_bin, ["project", "field-list", str(project_number), "--owner", owner, "--format", "json"])
    fields = {f["name"]: f for f in json.loads(raw).get("fields", [])}

    desired_custom = [
        ("Epic", "SINGLE_SELECT", ",".join(epic_ids)),
        ("Priority", "SINGLE_SELECT", "P0,P1,P2"),
        ("Workstream", "TEXT", None),
        ("Story ID", "TEXT", None),
        ("Traceability", "TEXT", None),
    ]
    for name, data_type, options in desired_custom:
        if name not in fields:
            args = ["project", "field-create", str(project_number), "--owner", owner, "--name", name, "--data-type", data_type]
            if options:
                args.extend(["--single-select-options", options])
            run_gh(gh_bin, args)

    refreshed = run_gh(gh_bin, ["project", "field-list", str(project_number), "--owner", owner, "--format", "json"])
    return {f["name"]: f for f in json.loads(refreshed).get("fields", [])}


def _norm_item_field(item: dict[str, Any], field_name: str) -> str | None:
    key_variants = {
        field_name,
        field_name.lower(),
        field_name.lower().replace(" ", "_"),
        field_name[0].lower() + field_name[1:].replace(" ", ""),
    }
    for key in key_variants:
        if key in item:
            val = item[key]
            if isinstance(val, dict):
                return val.get("name") or val.get("text")
            return None if val is None else str(val)
    return None


def sync_project_items(
    gh_bin: str,
    owner: str,
    project: dict[str, Any],
    manifest: dict[str, Any],
    issue_urls_by_story_id: dict[str, str],
) -> tuple[int, int]:
    project_number = int(project["number"])
    project_id = project["id"]
    epic_ids = [e["id"] for e in manifest["epics"]]
    fields = ensure_project_fields(gh_bin, owner, project_number, epic_ids)

    existing_raw = run_gh(gh_bin, ["project", "item-list", str(project_number), "--owner", owner, "--limit", "200", "--format", "json"])
    existing_items = json.loads(existing_raw).get("items", [])
    items_by_url: dict[str, dict[str, Any]] = {}
    for item in existing_items:
        url = (item.get("content") or {}).get("url")
        if url:
            items_by_url[url] = item

    status_field = fields["Status"]
    status_options = {opt["name"].lower(): opt for opt in status_field.get("options", [])}
    done_opt = status_options.get("done")
    todo_opt = status_options.get("todo") or status_options.get("backlog")

    epic_field = fields.get("Epic")
    epic_options = {opt["name"]: opt["id"] for opt in (epic_field or {}).get("options", [])}
    prio_field = fields.get("Priority")
    prio_options = {opt["name"]: opt["id"] for opt in (prio_field or {}).get("options", [])}
    epics_by_id = {e["id"]: e for e in manifest["epics"]}

    added = 0
    updated = 0
    for story in manifest["stories"]:
        url = issue_urls_by_story_id[story["id"]]
        item = items_by_url.get(url)
        is_new = item is None
        if is_new:
            add_raw = run_gh(gh_bin, ["project", "item-add", str(project_number), "--owner", owner, "--url", url, "--format", "json"])
            item = json.loads(add_raw)
            added += 1
        item_id = item["id"]
        item_dirty = False

        target_status_opt = done_opt if story["status"] == "DONE" else todo_opt
        if target_status_opt and (is_new or (_norm_item_field(item, "Status") or "").lower() != target_status_opt["name"].lower()):
            run_gh(gh_bin, [
                "project", "item-edit", "--id", item_id, "--project-id", project_id,
                "--field-id", status_field["id"], "--single-select-option-id", target_status_opt["id"],
            ])
            item_dirty = True
        if epic_field and story["epic"] in epic_options and (is_new or _norm_item_field(item, "Epic") != story["epic"]):
            run_gh(gh_bin, [
                "project", "item-edit", "--id", item_id, "--project-id", project_id,
                "--field-id", epic_field["id"], "--single-select-option-id", epic_options[story["epic"]],
            ])
            item_dirty = True
        if prio_field and story["priority"] in prio_options and (is_new or _norm_item_field(item, "Priority") != story["priority"]):
            run_gh(gh_bin, [
                "project", "item-edit", "--id", item_id, "--project-id", project_id,
                "--field-id", prio_field["id"], "--single-select-option-id", prio_options[story["priority"]],
            ])
            item_dirty = True
        for field_name, text_val in [
            ("Workstream", epics_by_id[story["epic"]]["workstream"]),
            ("Story ID", story["id"]),
            ("Traceability", ", ".join(story.get("traceability", []))),
        ]:
            fld = fields.get(field_name)
            if fld and (is_new or _norm_item_field(item, field_name) != text_val):
                run_gh(gh_bin, [
                    "project", "item-edit", "--id", item_id, "--project-id", project_id,
                    "--field-id", fld["id"], "--text", text_val,
                ])
                item_dirty = True
        if item_dirty:
            updated += 1

    return added, updated


def render_markdown(manifest: dict[str, Any]) -> str:
    stories_by_epic: dict[str, list[dict[str, Any]]] = {e["id"]: [] for e in manifest["epics"]}
    for story in manifest["stories"]:
        stories_by_epic[story["epic"]].append(story)

    total_stories = len(manifest["stories"])
    done_stories = sum(1 for s in manifest["stories"] if s["status"] == "DONE")
    pending_stories = total_stories - done_stories

    lines: list[str] = [
        "# UACRF Epics, User Stories & GitHub Project Management Backlog",
        "",
        f"> **Authoritative Backlog Source:** [`contracts/traceability/epics_and_stories.json`](../../contracts/traceability/epics_and_stories.json)  ",
        f"> **GitHub Project Title:** `{manifest['projectTitle']}` (`{manifest['repository']}`)  ",
        f"> **Baseline Commit:** `{manifest['sourceBaselineCommit']}` · **Invariant:** `{manifest['summary']['invariant']}`",
        "",
        f"**Rollup Summary:** `{len(manifest['epics'])}` Epics · `{total_stories}` User Stories (**{done_stories} Completed (`DONE`)**, **{pending_stories} Pending (`PENDING`)**)",
        "",
        "---",
        "",
        "## 1. Epic Portfolio Summary",
        "",
        "| Epic | Workstream | Completed | Pending | Total | Scope Summary |",
        "|---|---|---|---|---|---|",
    ]
    for epic in manifest["epics"]:
        ep_stories = stories_by_epic[epic["id"]]
        ep_done = sum(1 for s in ep_stories if s["status"] == "DONE")
        ep_pend = len(ep_stories) - ep_done
        lines.append(
            f"| **{epic['title']}** | {epic['workstream']} | `{ep_done}` | `{ep_pend}` | `{len(ep_stories)}` | {epic['description']} |"
        )

    lines.extend(["", "---", "", "## 2. Reverse-Engineered User Stories by Epic", ""])
    for epic in manifest["epics"]:
        ep_stories = stories_by_epic[epic["id"]]
        ep_done = sum(1 for s in ep_stories if s["status"] == "DONE")
        lines.extend([
            f"### {epic['title']} (`{ep_done}/{len(ep_stories)} Done`)",
            "",
            f"_{epic['description']}_",
            "",
            "| Story ID | Status | Priority | Persona | User Story | Acceptance Criteria | Traceability & Evidence |",
            "|---|---|---|---|---|---|---|",
        ])
        for st in ep_stories:
            badge = "`DONE`" if st["status"] == "DONE" else "`PENDING`"
            ac = "<br>".join(f"- {a}" for a in st["acceptanceCriteria"])
            trace = ", ".join(f"`{t}`" for t in st.get("traceability", []))
            ev = f"{trace}<br><small>{st.get('evidence', '')}</small>"
            lines.append(
                f"| **`{st['id']}`** | {badge} | `{st['priority']}` | {st['persona']} | **{st['title']}** — {st['story']} | {ac} | {ev} |"
            )
        lines.append("")

    lines.extend([
        "---",
        "",
        "## 3. Keeping GitHub Project Management in Sync Going Forward",
        "",
        "1. Update statuses, acceptance criteria, or add new User Stories in [`contracts/traceability/epics_and_stories.json`](../../contracts/traceability/epics_and_stories.json).",
        "2. Regenerate this Markdown view and verify planned diffs safely with zero GitHub writes:",
        "   ```bash",
        "   python3 infra/scripts/sync-github-project.py --render-md --dry-run",
        "   ```",
        "3. Apply idempotently to GitHub Milestones, Issues, and Projects v2 (`UACRF Product & Engineering Roadmap`):",
        "   ```bash",
        "   ~/.local/bin/gh auth login -h github.com -p https -s project,repo",
        "   python3 infra/scripts/sync-github-project.py --apply",
        "   ```",
        "",
    ])
    return "\n".join(lines)


def apply_sync(gh_bin: str, manifest: dict[str, Any], project_number: int | None = None) -> None:
    ensure_auth_scopes(gh_bin)
    repo = manifest["repository"]
    owner = manifest["owner"]
    rest_remaining, rest_reset = check_rest_quota(gh_bin)
    include_milestones = rest_remaining >= 15

    repo_id, existing_labels, existing_milestones, existing_issues = fetch_existing_github_state(gh_bin, repo)
    plan = compute_sync_plan(
        manifest,
        existing_labels,
        existing_milestones,
        existing_issues,
        include_milestones=include_milestones,
    )

    label_ids: dict[str, str] = {name: lbl["id"] for name, lbl in existing_labels.items()}
    for op in plan["labels"]:
        if op["action"] == "create":
            data = gh_graphql(
                gh_bin,
                """
                mutation($repositoryId: ID!, $name: String!, $color: String!, $description: String!) {
                  createLabel(input: {repositoryId: $repositoryId, name: $name, color: $color, description: $description}) {
                    label { id name }
                  }
                }
                """,
                {"repositoryId": repo_id, "name": op["name"], "color": op["color"], "description": op["description"]},
            )
            lbl = data["createLabel"]["label"]
            label_ids[lbl["name"]] = lbl["id"]
        else:
            gh_graphql(
                gh_bin,
                """
                mutation($id: ID!, $name: String!, $color: String!, $description: String!) {
                  updateLabel(input: {id: $id, name: $name, color: $color, description: $description}) {
                    label { id name }
                  }
                }
                """,
                {"id": op["id"], "name": op["name"], "color": op["color"], "description": op["description"]},
            )

    milestone_ids: dict[str, str] = {title: ms["id"] for title, ms in existing_milestones.items() if "id" in ms}
    if include_milestones:
        for op in plan["milestones"]:
            payload = {"title": op["title"], "state": op["state"], "description": op["description"]}
            if op["action"] == "create":
                created = gh_api_json(gh_bin, f"/repos/{repo}/milestones", method="POST", fields=payload)
                milestone_ids[op["title"]] = created["node_id"]
            else:
                updated = gh_api_json(gh_bin, f"/repos/{repo}/milestones/{op['number']}", method="PATCH", fields=payload)
                milestone_ids[op["title"]] = updated["node_id"]
    else:
        print(
            f"Note: REST core quota exhausted (remaining={rest_remaining}, reset={rest_reset}); "
            "deferring Milestone creation/updates while syncing all Labels, Issues & Project v2 via GraphQL.",
            file=sys.stderr,
        )

    issue_urls: dict[str, str] = {sid: issue["url"] for sid, issue in existing_issues.items()}
    for op in plan["issues"]:
        lbl_ids = [label_ids[lbl] for lbl in op["labels"]]
        ms_id = milestone_ids.get(op["epicTitle"]) if include_milestones else None
        if op["action"] == "create":
            create_input: dict[str, Any] = {
                "repositoryId": repo_id,
                "title": op["title"],
                "body": op["body"],
                "labelIds": lbl_ids,
            }
            if ms_id:
                create_input["milestoneId"] = ms_id
            created = gh_graphql(
                gh_bin,
                """
                mutation($input: CreateIssueInput!) {
                  createIssue(input: $input) {
                    issue { id number url state }
                  }
                }
                """,
                {"input": create_input},
            )["createIssue"]["issue"]
            issue_id = created["id"]
            issue_urls[op["storyId"]] = created["url"]
            if op["state"] == "closed":
                gh_graphql(
                    gh_bin,
                    """
                    mutation($issueId: ID!) {
                      closeIssue(input: {issueId: $issueId, stateReason: COMPLETED}) {
                        issue { id state }
                      }
                    }
                    """,
                    {"issueId": issue_id},
                )
        else:
            issue_id = op["id"]
            update_input: dict[str, Any] = {
                "id": issue_id,
                "title": op["title"],
                "body": op["body"],
                "labelIds": lbl_ids,
            }
            if ms_id:
                update_input["milestoneId"] = ms_id
            updated = gh_graphql(
                gh_bin,
                """
                mutation($input: UpdateIssueInput!) {
                  updateIssue(input: $input) {
                    issue { id number url state }
                  }
                }
                """,
                {"input": update_input},
            )["updateIssue"]["issue"]
            issue_urls[op["storyId"]] = updated["url"]
            if op["state"] != op.get("currentState"):
                if op["state"] == "closed":
                    gh_graphql(
                        gh_bin,
                        """
                        mutation($issueId: ID!) {
                          closeIssue(input: {issueId: $issueId, stateReason: COMPLETED}) {
                            issue { id state }
                          }
                        }
                        """,
                        {"issueId": issue_id},
                    )
                else:
                    gh_graphql(
                        gh_bin,
                        """
                        mutation($issueId: ID!) {
                          reopenIssue(input: {issueId: $issueId}) {
                            issue { id state }
                          }
                        }
                        """,
                        {"issueId": issue_id},
                    )

    project = ensure_project_v2(
        gh_bin, owner, repo_id, manifest["projectTitle"], explicit_number=project_number
    )
    added_items, synced_items = sync_project_items(gh_bin, owner, project, manifest, issue_urls)

    print(
        json.dumps(
            {
                "mode": "apply",
                "repository": repo,
                "projectTitle": project.get("title"),
                "projectNumber": project.get("number"),
                "projectUrl": project.get("url"),
                "milestonesSynced": include_milestones,
                "restCoreRemaining": rest_remaining,
                "restResetEpoch": rest_reset,
                "summary": plan["summary"],
                "labelsChanged": len(plan["labels"]),
                "milestonesChanged": len(plan["milestones"]),
                "issuesChanged": len(plan["issues"]),
                "projectItemsAdded": added_items,
                "projectItemsSynced": synced_items,
            },
            indent=2,
        )
    )


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Sync UACRF Epics & User Stories into GitHub Milestones, Issues, and Projects v2.")
    parser.add_argument("--manifest", type=Path, default=DEFAULT_MANIFEST, help="Path to epics_and_stories.json")
    parser.add_argument("--markdown-out", type=Path, default=DEFAULT_MARKDOWN, help="Path to EPICS_AND_USER_STORIES.md")
    parser.add_argument("--render-md", action="store_true", help="Render docs/traceability/EPICS_AND_USER_STORIES.md from manifest")
    parser.add_argument("--apply", action="store_true", help="Execute live mutations against GitHub API")
    parser.add_argument("--dry-run", action="store_true", help="Validate manifest and print planned sync summary without GitHub mutations (default)")
    parser.add_argument("--project-number", type=int, default=None, help="Existing GitHub Project v2 number to target")
    parser.add_argument("--gh-bin", type=str, default=None, help="Explicit path to gh binary")
    args = parser.parse_args(argv)

    manifest = load_manifest(args.manifest)

    if args.render_md:
        args.markdown_out.parent.mkdir(parents=True, exist_ok=True)
        args.markdown_out.write_text(render_markdown(manifest), encoding="utf-8")

    if not args.apply:
        plan = compute_sync_plan(manifest, {}, {}, {})
        print(
            json.dumps(
                {
                    "mode": "dry-run",
                    "manifest": str(args.manifest),
                    "markdownRendered": bool(args.render_md),
                    "repository": manifest["repository"],
                    "projectTitle": manifest["projectTitle"],
                    "summary": plan["summary"],
                    "plannedLabels": len(plan["labels"]),
                    "plannedMilestones": len(plan["milestones"]),
                    "plannedIssues": len(plan["issues"]),
                },
                indent=2,
            )
        )
        return 0

    gh_bin = resolve_gh_binary(args.gh_bin)
    apply_sync(gh_bin, manifest, project_number=args.project_number)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
