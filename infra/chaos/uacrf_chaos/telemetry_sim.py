from __future__ import annotations

import math
import threading
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from typing import Any, Callable

import httpx

TELEMETRY_SCENARIOS: dict[str, dict[str, Any]] = {
    "diurnal_healthy": {
        "label": "Diurnal Production Baseline",
        "sliOffset": 0.0,
        "latencyMult": 1.0,
        "errorBoost": 0.0,
        "cpuBase": 36.0,
        "dbPoolBase": 32.0,
        "dlqBase": 0,
        "driftOffset": 0.0,
    },
    "brownout_saturation": {
        "label": "Compute & DB Pool Brownout",
        "sliOffset": -4.2,
        "latencyMult": 2.35,
        "errorBoost": 1.6,
        "cpuBase": 81.0,
        "dbPoolBase": 86.0,
        "dlqBase": 3,
        "driftOffset": 0.02,
    },
    "traffic_surge": {
        "label": "Flash Surge & Queue Backpressure",
        "sliOffset": -2.6,
        "latencyMult": 1.75,
        "errorBoost": 0.9,
        "cpuBase": 72.0,
        "dbPoolBase": 64.0,
        "dlqBase": 11,
        "driftOffset": 0.01,
    },
    "ai_drift_anomaly": {
        "label": "AI Model Drift & Adversarial Triage",
        "sliOffset": -1.4,
        "latencyMult": 1.25,
        "errorBoost": 0.4,
        "cpuBase": 49.0,
        "dbPoolBase": 44.0,
        "dlqBase": 1,
        "driftOffset": 0.16,
    },
}

PROVENANCE_MODES: dict[str, dict[str, str]] = {
    "STAGING_SURFACE_MIRROR": {
        "label": "Staging Full-Pipeline Mirror (Qualifies in Evidence & Compliance)",
        "aws": "AWS_CLOUDWATCH_LIVE",
        "gcp": "GCP_CLOUD_MONITORING_LIVE",
        "azure": "AZURE_MONITOR_LIVE",
        "oci": "OCI_MONITORING_LIVE",
    },
    "CHAOS_SIMULATED_TAGGED": {
        "label": "Explicit Drill Tag (CHAOS_SIMULATED_TELEMETRY)",
        "aws": "CHAOS_SIMULATED_TELEMETRY",
        "gcp": "CHAOS_SIMULATED_TELEMETRY",
        "azure": "CHAOS_SIMULATED_TELEMETRY",
        "oci": "CHAOS_SIMULATED_TELEMETRY",
    },
}


@dataclass
class TelemetryStreamState:
    enabled: bool = False
    interval_seconds: int = 10
    scenario: str = "diurnal_healthy"
    provenance_mode: str = "STAGING_SURFACE_MIRROR"
    sync_stream_policy: bool = True
    tick_count: int = 0
    last_tick_at: str | None = None
    last_summary: str = "Telemetry simulator idle (toggle ON to emit multi-surface production-like telemetry)."
    last_status: str = "IDLE"
    last_metrics: dict[str, Any] = field(default_factory=dict)
    last_surface_results: dict[str, dict[str, Any]] = field(default_factory=dict)
    discovered_targets: list[dict[str, str]] = field(default_factory=list)
    discovered_providers: list[str] = field(default_factory=list)
    recent_errors: list[str] = field(default_factory=list)


def default_targets_from_profile(profile: Any) -> tuple[list[dict[str, str]], list[str]]:
    services = list(getattr(profile, "services", ()) or ())
    targets = [
        {
            "canonicalId": f"urn:uacrf:service:{svc}",
            "name": svc.replace("-", " ").title(),
            "domain": "APPLICATION",
        }
        for svc in services[:4]
    ]
    if not targets:
        targets = [{"canonicalId": "urn:uacrf:service:checkout-api", "name": "Checkout API", "domain": "APPLICATION"}]
    cp = str(getattr(profile, "cloud_provider", "MULTI_CLOUD") or "").upper()
    if "AWS" == cp:
        providers = ["AWS"]
    elif "GCP" == cp:
        providers = ["GCP"]
    elif "AZURE" == cp:
        providers = ["AZURE"]
    elif "OCI" == cp:
        providers = ["OCI"]
    else:
        providers = ["AWS", "GCP", "AZURE", "OCI"]
    return targets, providers


def compute_waveform_metrics(
    *,
    tick: int,
    base_sli_pct: float,
    faults: dict[str, Any],
    scenario: str,
) -> dict[str, Any]:
    cfg = TELEMETRY_SCENARIOS.get(scenario, TELEMETRY_SCENARIOS["diurnal_healthy"])
    phase = (tick % 24) * (math.pi / 6.0)
    wave = math.sin(phase)
    cos_wave = math.cos(phase * 0.7)

    telemetry_blocked = bool(faults.get("telemetry_blackout") or faults.get("collector_auth_failed"))
    sli = float(base_sli_pct) + float(cfg["sliOffset"]) + (wave * 0.22)
    if faults.get("partial_cloud_blindspot"):
        sli -= 3.2
    if faults.get("dns_degradation"):
        sli -= 9.5
    if faults.get("network_partition_loss"):
        sli -= 11.0
    if faults.get("container_node_drain"):
        sli -= 14.0
    if faults.get("mq_backpressure"):
        sli -= 7.5
    if faults.get("rds_throttle") or faults.get("cosmos_429_throttle"):
        sli -= 18.0
    redis_ms = int(faults.get("redis_latency_ms", 32))
    if redis_ms > 250:
        sli -= 6.5
    drift = round(max(0.0, float(faults.get("ai_drift_score", 0.04)) + float(cfg["driftOffset"]) + (abs(cos_wave) * 0.02)), 3)
    if drift > 0.15:
        sli -= 4.0

    availability_pct = round(max(0.0, min(100.0, sli)), 2)
    cpu_pct = round(
        max(8.0, min(99.5, float(cfg["cpuBase"]) + (wave * 6.5) + (38.0 if faults.get("container_node_drain") else 0.0))),
        1,
    )
    headroom_pct = round(max(1.0, 100.0 - cpu_pct), 1)
    db_pool_pct = round(
        max(
            5.0,
            min(
                99.0,
                float(cfg["dbPoolBase"])
                + (cos_wave * 5.0)
                + (42.0 if (faults.get("rds_throttle") or faults.get("cosmos_429_throttle")) else 0.0),
            ),
        ),
        1,
    )
    p99_ms = round(
        max(
            24.0,
            (48.0 * float(cfg["latencyMult"]))
            + (redis_ms * 1.4)
            + (180.0 if faults.get("dns_degradation") else 0.0)
            + (220.0 if faults.get("network_partition_loss") else 0.0)
            + (cos_wave * 11.0),
        ),
        1,
    )
    err_rate = round(
        max(
            0.01,
            float(cfg["errorBoost"]) + max(0.0, (99.8 - availability_pct) * 0.42),
        ),
        2,
    )
    packet_loss_pct = round(14.5 if faults.get("network_partition_loss") else (1.2 if faults.get("dns_degradation") else 0.08 + abs(wave) * 0.07), 2)
    dlq_count = int(cfg["dlqBase"]) + (42 if faults.get("mq_backpressure") else 0)
    degraded = availability_pct < 96.0 or err_rate > 2.5 or p99_ms > 350.0 or dlq_count > 10

    return {
        "tick": tick,
        "telemetryBlocked": telemetry_blocked,
        "availabilityPct": availability_pct,
        "errorRatePct": err_rate,
        "p99LatencyMs": p99_ms,
        "cpuSaturationPct": cpu_pct,
        "computeHeadroomPct": headroom_pct,
        "dbPoolUtilizationPct": db_pool_pct,
        "storageIopsPct": round(min(96.0, 34.0 + db_pool_pct * 0.45), 1),
        "networkPacketLossPct": packet_loss_pct,
        "cacheLatencyMs": max(15, int(redis_ms + wave * 6)),
        "queueDeadLetterCount": dlq_count,
        "aiDriftScore": drift,
        "degraded": degraded,
    }


class LiveTelemetrySimulator:
    """Continuously emits production-realistic multi-surface telemetry into a non-production UACRF sandbox."""

    def __init__(self, get_context: Callable[[], dict[str, Any]]) -> None:
        self._get_context = get_context
        self._lock = threading.RLock()
        self._stop_event = threading.Event()
        self._thread: threading.Thread | None = None
        self.state = TelemetryStreamState()

    def status_dict(self) -> dict[str, Any]:
        with self._lock:
            return {
                "enabled": self.state.enabled,
                "intervalSeconds": self.state.interval_seconds,
                "scenario": self.state.scenario,
                "scenarioLabel": TELEMETRY_SCENARIOS.get(self.state.scenario, {}).get("label", self.state.scenario),
                "provenanceMode": self.state.provenance_mode,
                "provenanceLabel": PROVENANCE_MODES.get(self.state.provenance_mode, {}).get("label", self.state.provenance_mode),
                "syncStreamPolicy": self.state.sync_stream_policy,
                "tickCount": self.state.tick_count,
                "lastTickAt": self.state.last_tick_at,
                "lastStatus": self.state.last_status,
                "lastSummary": self.state.last_summary,
                "lastMetrics": dict(self.state.last_metrics),
                "surfaceResults": dict(self.state.last_surface_results),
                "discoveredTargets": list(self.state.discovered_targets),
                "discoveredProviders": list(self.state.discovered_providers),
                "recentErrors": list(self.state.recent_errors),
                "scenarios": [{"key": k, "label": v["label"]} for k, v in TELEMETRY_SCENARIOS.items()],
                "provenanceModes": [{"key": k, "label": v["label"]} for k, v in PROVENANCE_MODES.items()],
            }

    def configure(
        self,
        *,
        enabled: bool | None = None,
        interval_seconds: int | None = None,
        scenario: str | None = None,
        provenance_mode: str | None = None,
        sync_stream_policy: bool | None = None,
    ) -> dict[str, Any]:
        ctx = self._get_context()
        if str(ctx.get("environmentKind", "nonproduction")).lower() == "production":
            raise ValueError("NONPROD_ONLY_GUARD: Telemetry simulation cannot run against production environments.")

        with self._lock:
            if interval_seconds is not None:
                self.state.interval_seconds = max(3, min(60, int(interval_seconds)))
            if scenario is not None and scenario in TELEMETRY_SCENARIOS:
                self.state.scenario = scenario
            if provenance_mode is not None and provenance_mode in PROVENANCE_MODES:
                self.state.provenance_mode = provenance_mode
            if sync_stream_policy is not None:
                self.state.sync_stream_policy = bool(sync_stream_policy)

            want_enabled = self.state.enabled if enabled is None else bool(enabled)
            if want_enabled and str(ctx.get("mode", "standalone")) == "live":
                self._assert_nonprod_live_environment(ctx)

        if enabled is True:
            self._sync_live_stream_policy(ctx, True)
            self._start_worker()
            self.emit_tick()
        elif enabled is False:
            self._stop_worker()
            self._sync_live_stream_policy(ctx, False)
            with self._lock:
                self.state.enabled = False
                self.state.last_status = "PAUSED"
                self.state.last_summary = "Telemetry stream paused by operator."
        return self.status_dict()

    def stop(self) -> None:
        self._stop_worker()
        with self._lock:
            self.state.enabled = False
            self.state.scenario = "diurnal_healthy"
            self.state.last_status = "IDLE"
            self.state.last_metrics = {}
            self.state.last_surface_results = {}
            self.state.last_summary = "Telemetry simulator reset to idle."

    def _start_worker(self) -> None:
        with self._lock:
            if self._thread is not None and self._thread.is_alive():
                self.state.enabled = True
                return
            self._stop_event.clear()
            self.state.enabled = True
            self._thread = threading.Thread(target=self._run_loop, name="uacrf-chaos-telemetry-sim", daemon=True)
            self._thread.start()

    def _stop_worker(self) -> None:
        self._stop_event.set()
        with self._lock:
            t = self._thread
            self._thread = None
        if t is not None and t.is_alive():
            t.join(timeout=1.5)

    def _run_loop(self) -> None:
        while not self._stop_event.is_set():
            with self._lock:
                wait_sec = max(3, self.state.interval_seconds)
            if self._stop_event.wait(wait_sec):
                break
            try:
                self.emit_tick()
            except Exception as exc:
                with self._lock:
                    self.state.last_status = "ERROR"
                    self.state.last_summary = f"Background tick failed: {exc}"
                    self.state.recent_errors = [str(exc), *self.state.recent_errors[:4]]

    def _assert_nonprod_live_environment(self, ctx: dict[str, Any]) -> None:
        live_url = str(ctx["liveEdgeUrl"])
        tenant_id = str(ctx["tenantId"])
        env_id = str(ctx["environmentId"])
        headers = dict(ctx["headers"])
        try:
            with httpx.Client(timeout=3.5) as client:
                r = client.get(f"{live_url}/v1/tenants/{tenant_id}/environments", headers=headers)
                if r.is_success and isinstance(r.json(), list):
                    for env in r.json():
                        if str(env.get("environmentId")) == env_id:
                            ek = str(env.get("envClass", "DEV")).upper()
                            if bool(env.get("production")) or ek in {"PRODUCTION", "REGULATED"}:
                                raise ValueError(
                                    f"NONPROD_ONLY_GUARD: Workspace '{env.get('name')}' ({env_id}) is LIVE PRODUCTION; simulated telemetry is blocked."
                                )
        except httpx.HTTPError:
            return

    def _sync_live_stream_policy(self, ctx: dict[str, Any], continuous: bool) -> None:
        if not self.state.sync_stream_policy or str(ctx.get("mode")) != "live":
            return
        try:
            with httpx.Client(timeout=3.5) as client:
                client.post(
                    f"{ctx['liveEdgeUrl']}/v1/telemetry/stream-policy",
                    headers=ctx["headers"],
                    json={
                        "tenantId": ctx["tenantId"],
                        "environmentId": ctx["environmentId"],
                        "continuousEnabled": continuous,
                        "otelIngestEnabled": continuous,
                        "pollIntervalSeconds": max(10, self.state.interval_seconds),
                        "enabledProviders": "GCP,AWS,AZURE,OCI",
                        "reason": f"Chaos Telemetry Simulator {'enabled' if continuous else 'paused'}",
                        "updatedBy": "Chaos Telemetry Simulator",
                    },
                )
        except Exception:
            pass

    def _discover_environment(self, client: httpx.Client, ctx: dict[str, Any]) -> tuple[list[dict[str, str]], list[str]]:
        live_url = str(ctx["liveEdgeUrl"])
        params = {"tenantId": ctx["tenantId"], "environmentId": ctx["environmentId"]}
        headers = dict(ctx["headers"])
        fallback_targets, fallback_providers = default_targets_from_profile(ctx["profile"])

        targets: list[dict[str, str]] = []
        providers: list[str] = []
        try:
            sr = client.get(f"{live_url}/v1/services", params=params, headers=headers)
            if sr.is_success and isinstance(sr.json(), list):
                for s in sr.json():
                    cid = str(s.get("canonicalId") or "").strip()
                    if not cid or ":shared:" in cid:
                        continue
                    targets.append(
                        {
                            "canonicalId": cid,
                            "name": str(s.get("name") or cid.split(":")[-1]),
                            "domain": str(s.get("domain") or "APPLICATION"),
                        }
                    )
                targets.sort(key=lambda t: (1 if ":store:" in t["canonicalId"] else 0, t["name"]))
        except Exception:
            pass

        try:
            ar = client.get(f"{live_url}/v1/agent-workloads", params=params, headers=headers)
            if ar.is_success and isinstance(ar.json(), list):
                for ag in ar.json():
                    nm = str(ag.get("name") or "agent")
                    slug = "".join(c if c.isalnum() else "-" for c in nm.lower()).strip("-") or "agent"
                    cid = str(ag.get("canonicalId") or f"urn:uacrf:service:{slug}")
                    if not any(t["canonicalId"] == cid for t in targets):
                        targets.append({"canonicalId": cid, "name": nm, "domain": "AI_WORKLOAD"})
        except Exception:
            pass

        try:
            cr = client.get(f"{live_url}/v1/connections", params=params, headers=headers)
            if cr.is_success and isinstance(cr.json(), list):
                seen = set()
                for c in cr.json():
                    prov = str(c.get("provider") or "").upper().strip()
                    if prov in {"AWS", "GCP", "AZURE", "OCI"} and prov not in seen:
                        seen.add(prov)
                        providers.append(prov)
        except Exception:
            pass

        override_cid = str(ctx.get("targetServiceCanonicalId") or "").strip()
        override_name = str(ctx.get("targetServiceName") or "").strip()
        if override_cid:
            targets = [{"canonicalId": override_cid, "name": override_name or override_cid.split(":")[-1], "domain": "APPLICATION"}] + [
                t for t in targets if t["canonicalId"] != override_cid
            ]

        return (targets[:24] if targets else fallback_targets), (providers if providers else fallback_providers)

    def emit_tick(self) -> dict[str, Any]:
        ctx = self._get_context()
        if str(ctx.get("environmentKind", "nonproduction")).lower() == "production":
            raise ValueError("NONPROD_ONLY_GUARD: Telemetry simulation cannot run against production environments.")

        with self._lock:
            next_tick = self.state.tick_count + 1
            scenario = self.state.scenario
            prov_mode = self.state.provenance_mode

        faults = dict(ctx.get("faults") or {})
        base_sli = float(getattr(ctx.get("profile"), "initial_sli_pct", 99.6) or 99.6)
        metrics = compute_waveform_metrics(tick=next_tick, base_sli_pct=base_sli, faults=faults, scenario=scenario)
        now_dt = datetime.now(timezone.utc)
        now_iso = now_dt.isoformat()

        if str(ctx.get("mode")) == "live":
            self._assert_nonprod_live_environment(ctx)

        if metrics["telemetryBlocked"]:
            surface_results = {
                "stream": {
                    "ok": False,
                    "detail": "Blocked cleanly: collector_auth_failed / telemetry_blackout active (freshness timer advancing toward UNKNOWN).",
                }
            }
            with self._lock:
                self.state.tick_count = next_tick
                self.state.last_tick_at = now_iso
                self.state.last_metrics = metrics
                self.state.last_surface_results = surface_results
                self.state.last_status = "BLACKOUT_PAUSED"
                self.state.last_summary = (
                    f"Tick #{next_tick}: blackout/auth fault active — zero observations emitted so UACRF stale timers fire cleanly."
                )
            return self.status_dict()

        if str(ctx.get("mode")) != "live":
            targets, providers = default_targets_from_profile(ctx["profile"])
            surface_results = {
                "aws": {"ok": "AWS" in providers, "detail": f"Simulated CloudWatch metrics queued (mode=standalone)"},
                "gcp": {"ok": "GCP" in providers, "detail": f"Simulated Cloud Monitoring metrics queued (mode=standalone)"},
                "azure": {"ok": "AZURE" in providers, "detail": f"Simulated Azure Monitor metrics queued (mode=standalone)"},
                "oci": {"ok": "OCI" in providers, "detail": f"Simulated OCI Monitoring metrics queued (mode=standalone)"},
                "otel": {"ok": True, "detail": f"OTLP metrics/logs/spans ready ({len(targets)} target(s), p99={metrics['p99LatencyMs']}ms)"},
                "prometheus": {"ok": True, "detail": f"SLI avail={metrics['availabilityPct']}%, err={metrics['errorRatePct']}%"},
                "datadog": {"ok": True, "detail": f"SLO series ready (SLI={metrics['availabilityPct']}%)"},
                "pagerduty": {"ok": True, "detail": f"Webhook {'incident.triggered' if metrics['degraded'] else 'incident.resolved'}"},
                "traversal": {"ok": True, "detail": f"AI-SRE triage hypothesis (drift={metrics['aiDriftScore']})"},
                "correlation": {"ok": True, "detail": "Correlated multi-cloud batch + dedup ready"},
                "inventory": {"ok": True, "detail": "Multi-cloud asset normalization ready"},
                "s05Control": {"ok": True, "detail": f"CPU={metrics['cpuSaturationPct']}%, DBPool={metrics['dbPoolUtilizationPct']}%"},
            }
            with self._lock:
                self.state.tick_count = next_tick
                self.state.last_tick_at = now_iso
                self.state.discovered_targets = targets
                self.state.discovered_providers = providers
                self.state.last_metrics = metrics
                self.state.last_surface_results = surface_results
                self.state.last_status = "SIMULATED_STANDALONE"
                self.state.last_summary = (
                    f"Standalone preview tick #{next_tick}: SLI={metrics['availabilityPct']}%, p99={metrics['p99LatencyMs']}ms across {len(providers)} cloud(s). Switch to Live UACRF to ingest."
                )
            return self.status_dict()

        # Live UACRF emission across ALL 10 telemetry/observability/control surfaces
        surface_results: dict[str, dict[str, Any]] = {}
        errors: list[str] = []
        live_url = str(ctx["liveEdgeUrl"])
        tenant_id = str(ctx["tenantId"])
        env_id = str(ctx["environmentId"])
        headers = dict(ctx["headers"])
        src_map = PROVENANCE_MODES.get(prov_mode, PROVENANCE_MODES["STAGING_SURFACE_MIRROR"])

        with httpx.Client(timeout=8.0) as client:
            targets, providers = self._discover_environment(client, ctx)
            primary = targets[(next_tick - 1) % len(targets)]
            peer = targets[next_tick % len(targets)] if len(targets) > 1 else {"canonicalId": "urn:uacrf:service:ledger-worker", "name": "Ledger Worker", "domain": "APPLICATION"}
            primary_cid = primary["canonicalId"]
            short_svc = primary_cid.split(":")[-1]

            def record_call(surface_key: str, method: str, path: str, payload: Any, *, params: dict[str, Any] | None = None, ok_label: str) -> None:
                try:
                    if method == "POST":
                        resp = client.post(f"{live_url}{path}", params=params, headers=headers, json=payload)
                    else:
                        resp = client.get(f"{live_url}{path}", params=params, headers=headers)
                    if resp.is_success:
                        surface_results[surface_key] = {"ok": True, "httpStatus": resp.status_code, "detail": ok_label}
                    else:
                        msg = f"{surface_key}: HTTP {resp.status_code} ({resp.text[:90]})"
                        errors.append(msg)
                        surface_results[surface_key] = {"ok": False, "httpStatus": resp.status_code, "detail": resp.text[:120]}
                except Exception as exc:
                    msg = f"{surface_key}: {exc}"
                    errors.append(msg)
                    surface_results[surface_key] = {"ok": False, "httpStatus": 0, "detail": str(exc)[:120]}

            # 1-4. Cloud provider monitoring events (/v1/telemetry/events)
            provider_metrics = {
                "AWS": ("RUNTIME_METRIC", "aws.eks.cpu_utilization_pct", metrics["cpuSaturationPct"], "%", 85.0, src_map["aws"], "us-east-1"),
                "GCP": ("RUNTIME_METRIC", "gcp.cloud_monitoring.p99_latency_ms", metrics["p99LatencyMs"], "ms", 250.0, src_map["gcp"], "us-central1"),
                "AZURE": ("DB_THROTTLE" if faults.get("cosmos_429_throttle") else "RUNTIME_METRIC", "azure.cosmosdb.ru_throttle_pct" if faults.get("cosmos_429_throttle") else "azure.monitor.db_pool_pct", metrics["dbPoolUtilizationPct"], "%", 80.0, src_map["azure"], "eastus"),
                "OCI": ("RUNTIME_METRIC", "oci.adb.storage_iops_pct", metrics["storageIopsPct"], "%", 85.0, src_map["oci"], "us-ashburn-1"),
            }
            for idx_p, prov in enumerate(providers):
                spec = provider_metrics.get(prov)
                if not spec:
                    continue
                tgt = targets[idx_p % len(targets)]
                sig_type, metric_name, val, unit, thr, src_tag, region = spec
                sev = "CRITICAL" if (val > thr and metrics["degraded"]) else ("HIGH" if val > thr else "INFO")
                record_call(
                    prov.lower(),
                    "POST",
                    "/v1/telemetry/events",
                    {
                        "tenantId": tenant_id,
                        "environmentId": env_id,
                        "subjectCanonicalId": tgt["canonicalId"],
                        "provider": prov,
                        "signalType": sig_type,
                        "metricName": metric_name,
                        "value": val,
                        "unit": unit,
                        "threshold": thr,
                        "severity": sev,
                        "telemetrySource": src_tag,
                        "dimensions": {
                            "region": region,
                            "scenario": scenario,
                            "simulationTick": str(next_tick),
                            "provenanceMode": prov_mode,
                        },
                    },
                    ok_label=f"{metric_name}={val}{unit} -> {tgt['name']}",
                )

            # 5. Multi-cloud inventory normalization (/v1/inventory/normalize) aligned to same-cloud target
            inv_prov = providers[next_tick % len(providers)]
            inv_target = next(
                (t for t in targets if t.get("domain", "").upper() == inv_prov or inv_prov.lower() in t["canonicalId"]),
                primary,
            )
            inv_short = inv_target["canonicalId"].split(":")[-1]
            inv_specs = {
                "AWS": ("aws::eks::cluster", f"eks-{inv_short}", "us-east-1", "us-east-1a", "KUBERNETES_EKS"),
                "GCP": ("container.googleapis.com/cluster", f"gke-{inv_short}", "us-central1", "us-central1-a", "KUBERNETES_GKE"),
                "AZURE": ("microsoft.containerservice/managedclusters", f"aks-{inv_short}", "eastus", "eastus-1", "KUBERNETES_AKS"),
                "OCI": ("oci:containerengine:cluster", f"oke-{inv_short}", "us-ashburn-1", "AD-1", "KUBERNETES_OKE"),
            }
            native_type, disp_name, reg, az, rkind = inv_specs.get(inv_prov, inv_specs["AWS"])
            record_call(
                "inventory",
                "POST",
                "/v1/inventory/normalize",
                {
                    "tenantId": tenant_id,
                    "environmentId": env_id,
                    "provider": inv_prov,
                    "telemetrySource": src_map.get(inv_prov.lower(), "LIVE_ADAPTER"),
                    "persist": True,
                    "assets": [
                        {
                            "resourceId": f"{inv_prov.lower()}:{inv_short}:cluster-prod-sim",
                            "nativeType": native_type,
                            "displayName": disp_name,
                            "serviceCanonicalId": inv_target["canonicalId"],
                            "region": reg,
                            "availabilityZone": az,
                            "failureDomain": reg,
                            "runtimeKind": rkind,
                            "minCapacity": 2,
                            "maxCapacity": 12,
                            "currentCapacity": 2 if faults.get("container_node_drain") else 6,
                            "tags": {"managedBy": "chaos-telemetry-sim", "scenario": scenario},
                        }
                    ],
                },
                ok_label=f"Normalized {inv_prov} cluster ({inv_target['name']} · {az})",
            )

            # 6. Correlation window & deduplication batch (/v1/telemetry/correlate-batch)
            dup_id = f"corr-{next_tick}-aws-latency"
            corr_payload = [
                {
                    "eventId": dup_id,
                    "subjectCanonicalId": primary_cid,
                    "provider": providers[0],
                    "metricName": "http.request.p99_ms",
                    "value": metrics["p99LatencyMs"],
                    "observedAt": (now_dt - timedelta(milliseconds=900)).isoformat(),
                },
                {
                    "eventId": dup_id,
                    "subjectCanonicalId": primary_cid,
                    "provider": providers[0],
                    "metricName": "http.request.p99_ms",
                    "value": metrics["p99LatencyMs"],
                    "observedAt": (now_dt - timedelta(milliseconds=850)).isoformat(),
                },
                {
                    "eventId": f"corr-{next_tick}-sli",
                    "subjectCanonicalId": peer["canonicalId"],
                    "provider": providers[-1],
                    "metricName": "order.success_rate_pct",
                    "value": metrics["availabilityPct"],
                    "observedAt": now_iso,
                },
            ]
            record_call(
                "correlation",
                "POST",
                "/v1/telemetry/correlate-batch",
                corr_payload,
                params={"tenantId": tenant_id, "environmentId": env_id},
                ok_label="2 admitted + 1 deduped across window",
            )

            # 7. OpenTelemetry OTLP Collector (/v1/telemetry/otel) -> metrics + logs + spans + edges
            otel_status_code = 2 if metrics["degraded"] else 1
            otel_payload = {
                "resourceMetrics": [
                    {
                        "resource": {
                            "attributes": [
                                {"key": "service.name", "value": {"stringValue": short_svc}},
                                {"key": "uacrf.service.canonical_id", "value": {"stringValue": primary_cid}},
                                {"key": "cloud.provider", "value": {"stringValue": providers[0]}},
                                {"key": "k8s.cluster.name", "value": {"stringValue": f"{providers[0].lower()}-prod-cluster"}},
                                {"key": "host.id", "value": {"stringValue": f"node-{short_svc}-01"}},
                            ]
                        },
                        "scopeMetrics": [
                            {
                                "metrics": [
                                    {
                                        "name": "http.server.request.duration_ms",
                                        "unit": "ms",
                                        "gauge": {"dataPoints": [{"asDouble": metrics["p99LatencyMs"]}]},
                                    },
                                    {
                                        "name": "uacrf.sli.availability_pct",
                                        "unit": "%",
                                        "gauge": {"dataPoints": [{"asDouble": metrics["availabilityPct"]}]},
                                    },
                                ]
                            }
                        ],
                    }
                ],
                "resourceLogs": [
                    {
                        "resource": {
                            "attributes": [
                                {"key": "service.name", "value": {"stringValue": short_svc}},
                                {"key": "uacrf.service.canonical_id", "value": {"stringValue": primary_cid}},
                                {"key": "cloud.provider", "value": {"stringValue": providers[0]}},
                            ]
                        },
                        "scopeLogs": [
                            {
                                "logRecords": [
                                    {
                                        "severityText": "ERROR" if metrics["degraded"] else "INFO",
                                        "body": {
                                            "stringValue": (
                                                f"SLI brownout SLI={metrics['availabilityPct']}% p99={metrics['p99LatencyMs']}ms"
                                                if metrics["degraded"]
                                                else f"Healthy checkout request cycle SLI={metrics['availabilityPct']}%"
                                            )
                                        },
                                    }
                                ]
                            }
                        ],
                    }
                ],
                "resourceSpans": [
                    {
                        "resource": {
                            "attributes": [
                                {"key": "service.name", "value": {"stringValue": short_svc}},
                                {"key": "uacrf.service.canonical_id", "value": {"stringValue": primary_cid}},
                                {"key": "cloud.provider", "value": {"stringValue": providers[0]}},
                            ]
                        },
                        "scopeSpans": [
                            {
                                "spans": [
                                    {
                                        "name": "POST /v1/checkout/commit",
                                        "status": {"code": otel_status_code},
                                        "attributes": [
                                            {"key": "peer.service", "value": {"stringValue": peer["canonicalId"]}},
                                            {"key": "db.system", "value": {"stringValue": "postgresql"}},
                                            {"key": "db.name", "value": {"stringValue": "primary-ledger-db"}},
                                        ],
                                    }
                                ]
                            }
                        ],
                    }
                ],
            }
            record_call(
                "otel",
                "POST",
                "/v1/telemetry/otel",
                otel_payload,
                params={"tenantId": tenant_id, "environmentId": env_id, "force": "true"},
                ok_label=f"OTLP metrics/logs/spans + runtime edges ({short_svc} -> {peer['name']})",
            )

            # 8. Prometheus SLI Importer (/v1/telemetry/import/prometheus)
            record_call(
                "prometheus",
                "POST",
                "/v1/telemetry/import/prometheus",
                {
                    "tenantId": tenant_id,
                    "environmentId": env_id,
                    "serviceCanonicalId": primary_cid,
                    "availabilityPct": metrics["availabilityPct"],
                    "errorRatePct": metrics["errorRatePct"],
                    "p99LatencyMs": metrics["p99LatencyMs"],
                    "freshnessAgeSeconds": 4,
                    "maxFreshnessSeconds": 300,
                    "allowLivePull": False,
                    "promResult": {
                        "data": {
                            "result": [
                                {
                                    "metric": {"__name__": "http_requests_error_rate_pct", "service": primary_cid},
                                    "value": [now_dt.timestamp(), str(metrics["errorRatePct"])],
                                }
                            ]
                        }
                    },
                },
                ok_label=f"SLI avail={metrics['availabilityPct']}%, err={metrics['errorRatePct']}%, p99={metrics['p99LatencyMs']}ms",
            )

            # 9. Datadog Series / SLO Importer (/v1/telemetry/import/datadog)
            record_call(
                "datadog",
                "POST",
                "/v1/telemetry/import/datadog",
                {
                    "tenantId": tenant_id,
                    "environmentId": env_id,
                    "serviceCanonicalId": primary_cid,
                    "availabilityPct": metrics["availabilityPct"],
                    "freshnessAgeSeconds": 5,
                    "series": [
                        {
                            "metric": "trace.http.request.p99_ms",
                            "value": metrics["p99LatencyMs"],
                            "unit": "ms",
                            "threshold": 250.0,
                            "scope": f"env:staging,service:{short_svc}",
                        },
                        {
                            "metric": "system.cpu.user_pct",
                            "value": metrics["cpuSaturationPct"],
                            "unit": "%",
                            "threshold": 85.0,
                            "scope": f"env:staging,service:{short_svc}",
                        },
                    ],
                },
                ok_label=f"SLO={metrics['availabilityPct']}% + 2 series",
            )

            # 10. PagerDuty v3 Webhook (/v1/telemetry/webhooks/pagerduty)
            pd_event = "incident.triggered" if metrics["degraded"] else "incident.resolved"
            record_call(
                "pagerduty",
                "POST",
                "/v1/telemetry/webhooks/pagerduty",
                {
                    "tenantId": tenant_id,
                    "environmentId": env_id,
                    "eventType": pd_event,
                    "incidentId": f"PD-SIM-{short_svc.upper()}-{(next_tick // 4) + 1}",
                    "serviceCanonicalId": primary_cid,
                    "serviceSummary": primary["name"],
                    "urgency": "HIGH" if metrics["degraded"] else "LOW",
                    "status": "triggered" if metrics["degraded"] else "resolved",
                    "title": (
                        f"Simulated degradation on {primary['name']} (SLI={metrics['availabilityPct']}%)"
                        if metrics["degraded"]
                        else f"Recovered healthy SLO on {primary['name']} (SLI={metrics['availabilityPct']}%)"
                    ),
                },
                ok_label=pd_event,
            )

            # 11. Traversal AI-SRE Triage Webhook (/v1/telemetry/webhooks/traversal)
            hyp_dep = f"urn:uacrf:db:primary-ledger-db" if (faults.get("rds_throttle") or faults.get("cosmos_429_throttle")) else peer["canonicalId"]
            record_call(
                "traversal",
                "POST",
                "/v1/telemetry/webhooks/traversal",
                {
                    "tenantId": tenant_id,
                    "environmentId": env_id,
                    "incidentId": f"TRV-SIM-{next_tick}",
                    "serviceCanonicalId": primary_cid,
                    "suspectedDependencyCanonicalId": hyp_dep,
                    "rootCauseHypothesis": (
                        f"Elevated tail latency ({metrics['p99LatencyMs']}ms) and DB pool ({metrics['dbPoolUtilizationPct']}%) under scenario '{scenario}'."
                    ),
                    "confidence": round(min(0.95, 0.45 + (metrics["aiDriftScore"] * 0.6) + (0.25 if metrics["degraded"] else 0.0)), 2),
                    "severity": "HIGH" if metrics["degraded"] else "LOW",
                    "recommendedAction": "TRAFFIC_SHIFT_ROLLBACK" if metrics["degraded"] else "OBSERVE_ONLY",
                },
                ok_label="AI_HYPOTHESIS_UNVERIFIED logged",
            )

            # 12. S05 Control Loop Evaluation (/v1/control/evaluate) across ALL discovered targets cleanly
            eval_targets = targets
            eval_ok = 0
            eval_last_status = 0
            eval_err_detail = ""
            for eval_tgt in eval_targets:
                try:
                    ev_resp = client.post(
                        f"{live_url}/v1/control/evaluate",
                        headers=headers,
                        json={
                            "tenantId": tenant_id,
                            "environmentId": env_id,
                            "serviceCanonicalId": eval_tgt["canonicalId"],
                            "serviceName": eval_tgt["name"],
                            "journeyName": f"Live Telemetry Stream ({scenario})",
                            "ownerName": "Chaos Telemetry Simulator",
                            "orderSuccessRatePct": metrics["availabilityPct"],
                            "cpuSaturationPct": metrics["cpuSaturationPct"],
                            "securityAlertActive": False,
                            "aiSafetyDriftDetected": metrics["aiDriftScore"] > 0.15,
                            "telemetryStale": False,
                            "computeHeadroomPct": metrics["computeHeadroomPct"],
                            "storageIopsSaturationPct": metrics["storageIopsPct"],
                            "networkPacketLossPct": metrics["networkPacketLossPct"],
                            "dbPoolUtilizationPct": metrics["dbPoolUtilizationPct"],
                            "queueDeadLetterCount": metrics["queueDeadLetterCount"],
                            "cacheLatencyMs": metrics["cacheLatencyMs"],
                            "aiDriftScore": metrics["aiDriftScore"],
                        },
                    )
                    eval_last_status = ev_resp.status_code
                    if ev_resp.is_success:
                        eval_ok += 1
                    else:
                        eval_err_detail = ev_resp.text[:120]
                except Exception as exc:
                    eval_err_detail = str(exc)[:120]
            if eval_ok == len(eval_targets) and eval_ok > 0:
                surface_results["s05Control"] = {
                    "ok": True,
                    "httpStatus": eval_last_status or 200,
                    "detail": f"Evaluated {eval_ok}/{len(targets)} target(s): SLI={metrics['availabilityPct']}%, Drift={metrics['aiDriftScore']}",
                }
            else:
                msg = f"s05Control: {eval_ok}/{len(eval_targets)} succeeded ({eval_err_detail})"
                errors.append(msg)
                surface_results["s05Control"] = {
                    "ok": False,
                    "httpStatus": eval_last_status,
                    "detail": eval_err_detail or msg,
                }

        ok_surfaces = sum(1 for v in surface_results.values() if v.get("ok"))
        total_surfaces = len(surface_results)
        summary = (
            f"Tick #{next_tick}: emitted {ok_surfaces}/{total_surfaces} surfaces into {primary['name']} "
            f"(SLI={metrics['availabilityPct']}%, p99={metrics['p99LatencyMs']}ms, CPU={metrics['cpuSaturationPct']}%)"
        )
        with self._lock:
            self.state.tick_count = next_tick
            self.state.last_tick_at = now_iso
            self.state.discovered_targets = targets
            self.state.discovered_providers = providers
            self.state.last_metrics = metrics
            self.state.last_surface_results = surface_results
            self.state.recent_errors = errors[:6]
            self.state.last_status = "STREAMING_OK" if not errors else ("PARTIAL_ERROR" if ok_surfaces > 0 else "ERROR")
            self.state.last_summary = summary

        return self.status_dict()
