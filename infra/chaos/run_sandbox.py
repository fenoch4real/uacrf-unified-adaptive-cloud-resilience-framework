from __future__ import annotations

import argparse
import html
import json
import os
import socket
import subprocess
import sys
import threading
import time
from datetime import datetime, timezone
from pathlib import Path
from typing import Any

import uvicorn

from uacrf_chaos.target_server import app as sandbox_app


def _find_free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def _start_embedded_server(port: int) -> tuple[uvicorn.Server, threading.Thread]:
    config = uvicorn.Config(sandbox_app, host="127.0.0.1", port=port, log_level="warning")
    server = uvicorn.Server(config)
    thread = threading.Thread(target=server.run, daemon=True)
    thread.start()
    deadline = time.time() + 10.0
    while time.time() < deadline:
        try:
            with socket.create_connection(("127.0.0.1", port), timeout=0.5):
                return server, thread
        except OSError:
            time.sleep(0.1)
    raise RuntimeError(f"Embedded UACRF chaos sandbox server failed to start on port {port}")


def _filter_experiments(exp_dir: Path, case_study: str) -> list[Path]:
    all_exps = sorted(exp_dir.glob("*.json"))
    if case_study == "all":
        return all_exps
    filtered: list[Path] = []
    for p in all_exps:
        data = json.loads(p.read_text(encoding="utf-8"))
        tags = {t.lower() for t in data.get("tags", [])}
        if case_study.lower() in tags:
            filtered.append(p)
    return filtered


def _extract_journal_summary(exp_path: Path, journal_path: Path, exit_code: int) -> dict[str, Any]:
    journal = json.loads(journal_path.read_text(encoding="utf-8")) if journal_path.exists() else {}
    status = journal.get("status", "failed")
    steady = journal.get("steady_states") or {}
    before_ok = bool((steady.get("before") or {}).get("steady_state_met", False))
    after_ok = bool((steady.get("after") or {}).get("steady_state_met", False))
    exp_meta = journal.get("experiment", {})
    passed = exit_code == 0 and status == "completed" and before_ok and after_ok
    return {
        "file": exp_path.name,
        "title": exp_meta.get("title", exp_path.stem),
        "tags": exp_meta.get("tags", []),
        "status": status,
        "beforeSteadyStateMet": before_ok,
        "afterSteadyStateMet": after_ok,
        "durationSeconds": round(float(journal.get("duration", 0.0)), 3),
        "passed": passed,
        "journalPath": str(journal_path),
    }


def _render_scorecard(results: list[dict[str, Any]], out_dir: Path, case_study: str) -> None:
    passed_count = sum(1 for r in results if r["passed"])
    payload = {
        "generatedAt": datetime.now(timezone.utc).isoformat(),
        "caseStudyFilter": case_study,
        "totalExperiments": len(results),
        "passedExperiments": passed_count,
        "failedExperiments": len(results) - passed_count,
        "overallPassed": passed_count == len(results) and len(results) > 0,
        "results": results,
    }
    (out_dir / "scorecard.json").write_text(json.dumps(payload, indent=2) + "\n", encoding="utf-8")

    md_lines = [
        "# UACRF Chaos & Multi-Cloud Simulation Scorecard",
        "",
        f"- **Generated:** `{payload['generatedAt']}`",
        f"- **Scope:** `{case_study}` · **Passed:** `{passed_count}/{len(results)}`",
        "",
        "| Experiment | Status | Before SS | After SS | Duration | Result |",
        "|---|---|---|---|---|---|",
    ]
    rows_html = []
    for r in results:
        badge = "PASS" if r["passed"] else "FAIL"
        md_lines.append(
            f"| `{r['file']}` — {r['title']} | `{r['status']}` | `{r['beforeSteadyStateMet']}` | `{r['afterSteadyStateMet']}` | `{r['durationSeconds']}s` | **{badge}** |"
        )
        pill_bg = "#ecfdf5" if r["passed"] else "#fef2f2"
        pill_fg = "#047857" if r["passed"] else "#b91c1c"
        pill_bd = "#a7f3d0" if r["passed"] else "#fecaca"
        rows_html.append(
            f"<tr>"
            f"<td><code>{html.escape(r['file'])}</code><div style='color:#475569;font-size:12px;margin-top:2px'>{html.escape(r['title'])}</div></td>"
            f"<td>{html.escape(r['status'])}</td>"
            f"<td>{r['beforeSteadyStateMet']} / {r['afterSteadyStateMet']}</td>"
            f"<td>{r['durationSeconds']}s</td>"
            f"<td><span style='display:inline-block;padding:3px 10px;border-radius:999px;font-weight:700;font-size:11px;background:{pill_bg};color:{pill_fg};border:1px solid {pill_bd}'>{badge}</span></td>"
            f"</tr>"
        )

    (out_dir / "scorecard.md").write_text("\n".join(md_lines) + "\n", encoding="utf-8")

    html_doc = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <title>UACRF Chaos Simulation Scorecard</title>
  <style>
    body {{ font-family: -apple-system, BlinkMacSystemFont, 'SF Pro Text', Inter, sans-serif; background:#f8fafc; color:#0f172a; margin:0; padding:32px; }}
    .card {{ max-width:1080px; margin:0 auto; background:#ffffff; border:1px solid #cbd5e1; border-radius:18px; overflow:hidden; box-shadow:0 2px 10px rgba(15,23,42,0.04); }}
    .hdr {{ padding:22px 28px; background:#ffffff; border-bottom:1px solid #e2e8f0; display:flex; justify-content:space-between; align-items:center; }}
    .eyebrow {{ font-size:11px; font-weight:700; letter-spacing:1.2px; color:#047857; text-transform:uppercase; }}
    h1 {{ margin:4px 0 0; font-size:20px; }}
    .stat {{ font-size:13px; font-weight:700; padding:6px 14px; border-radius:999px; background:#ecfdf5; color:#065f46; border:1px solid #a7f3d0; }}
    table {{ width:100%; border-collapse:collapse; font-size:13px; }}
    th {{ text-align:left; background:#f8fafc; color:#475569; font-size:11px; text-transform:uppercase; letter-spacing:0.6px; padding:12px 20px; border-bottom:1px solid #e2e8f0; }}
    td {{ padding:14px 20px; border-bottom:1px solid #f1f5f9; vertical-align:top; }}
  </style>
</head>
<body>
  <div class="card">
    <div class="hdr">
      <div>
        <div class="eyebrow">UACRF Chaos Toolkit Verification</div>
        <h1>Multi-Cloud Resilience &amp; Case-Study Scorecard</h1>
      </div>
      <div class="stat">{passed_count} / {len(results)} Experiments Passed</div>
    </div>
    <table>
      <thead>
        <tr><th>Experiment</th><th>Chaos Status</th><th>Steady State (Before / After)</th><th>Duration</th><th>Verdict</th></tr>
      </thead>
      <tbody>{''.join(rows_html)}</tbody>
    </table>
  </div>
</body>
</html>
"""
    (out_dir / "scorecard.html").write_text(html_doc, encoding="utf-8")


def run_suite(case_study: str = "all", out_dir: Path | None = None, external_url: str | None = None) -> dict[str, Any]:
    chaos_root = Path(__file__).resolve().parent
    exp_dir = chaos_root / "experiments"
    artifacts_dir = (out_dir or (chaos_root / "artifacts")).resolve()
    journals_dir = artifacts_dir / "journals"
    journals_dir.mkdir(parents=True, exist_ok=True)

    experiments = _filter_experiments(exp_dir, case_study)
    if not experiments:
        raise ValueError(f"No experiments matched case study '{case_study}'.")

    embedded: tuple[uvicorn.Server, threading.Thread] | None = None
    env = os.environ.copy()
    env["PYTHONPATH"] = f"{chaos_root}{os.pathsep}{env.get('PYTHONPATH', '')}".rstrip(os.pathsep)

    if external_url:
        env["UACRF_CHAOS_SANDBOX_URL"] = external_url
    elif not os.getenv("UACRF_CHAOS_SANDBOX_URL"):
        port = _find_free_port()
        embedded = _start_embedded_server(port)
        env["UACRF_CHAOS_SANDBOX_URL"] = f"http://127.0.0.1:{port}"

    chaos_bin = Path(sys.executable).parent / "chaos"
    if not chaos_bin.exists():
        chaos_cmd_base = [sys.executable, "-m", "chaostoolkit"]
    else:
        chaos_cmd_base = [str(chaos_bin)]

    results: list[dict[str, Any]] = []
    try:
        for exp in experiments:
            import httpx
            httpx.post(f"{env['UACRF_CHAOS_SANDBOX_URL']}/admin/reset", timeout=5.0)
            journal_path = journals_dir / f"{exp.stem}-journal.json"
            log_path = journals_dir / f"{exp.stem}.log"
            cmd = [*chaos_cmd_base, "--log-file", str(log_path), "run", "--journal-path", str(journal_path), str(exp)]
            proc = subprocess.run(cmd, cwd=str(chaos_root), env=env, capture_output=True, text=True)
            results.append(_extract_journal_summary(exp, journal_path, proc.returncode))
    finally:
        if embedded is not None:
            server, thread = embedded
            server.should_exit = True
            thread.join(timeout=5.0)

    _render_scorecard(results, artifacts_dir, case_study)
    return json.loads((artifacts_dir / "scorecard.json").read_text(encoding="utf-8"))


def main() -> int:
    parser = argparse.ArgumentParser(description="Run UACRF Chaos Toolkit & Case Study Sandbox Suite")
    parser.add_argument(
        "--case-study",
        default="all",
        choices=["all", "northstar", "aws-retail", "gcp-boutique", "azure-store", "oci-cloud", "dns", "network", "infra"],
    )
    parser.add_argument("--output-dir", default=None)
    parser.add_argument("--sandbox-url", default=None)
    args = parser.parse_args()

    out = Path(args.output_dir) if args.output_dir else None
    summary = run_suite(case_study=args.case_study, out_dir=out, external_url=args.sandbox_url)
    print(json.dumps({"passed": summary["passedExperiments"], "total": summary["totalExperiments"], "overallPassed": summary["overallPassed"]}))
    return 0 if summary["overallPassed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
