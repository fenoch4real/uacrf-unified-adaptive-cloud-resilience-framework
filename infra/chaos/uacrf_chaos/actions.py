from __future__ import annotations

import os
from typing import Any

import httpx

from .probes import base_sandbox_url, ensure_safe_target


def select_case_study(case_study: str) -> dict[str, Any]:
    resp = httpx.post(
        f"{base_sandbox_url()}/case-study/select",
        json={"case_study": case_study},
        timeout=5.0,
    )
    resp.raise_for_status()
    return resp.json()


def set_sandbox_faults(updates: dict[str, Any]) -> dict[str, Any]:
    """Update simulator fault flags cleanly (and optionally push matching Toxiproxy toxics)."""
    resp = httpx.post(
        f"{base_sandbox_url()}/admin/faults",
        json={"updates": updates},
        timeout=5.0,
    )
    resp.raise_for_status()

    toxiproxy_url = os.getenv("UACRF_TOXIPROXY_URL", "").strip()
    if toxiproxy_url:
        _sync_optional_toxiproxy(ensure_safe_target(toxiproxy_url), updates)
    return resp.json()


def _guard_nonprod_scope(environment_kind: str = "nonproduction") -> None:
    if (environment_kind or "nonproduction").strip().lower() == "production":
        raise ValueError("NONPROD_ONLY_GUARD: Infra/network chaos actions are strictly blocked for production targets.")


def inject_dns_fault(active: bool = True, environment_kind: str = "nonproduction") -> dict[str, Any]:
    """Simulate DNS primary-zone resolution timeout/NXDOMAIN in non-production targets."""
    _guard_nonprod_scope(environment_kind)
    return set_sandbox_faults({"dns_degradation": active})


def inject_network_fault(active: bool = True, environment_kind: str = "nonproduction") -> dict[str, Any]:
    """Inject cross-AZ network packet loss / partition via Toxiproxy & simulator."""
    _guard_nonprod_scope(environment_kind)
    return set_sandbox_faults({"network_partition_loss": active})


def inject_infra_container_fault(active: bool = True, environment_kind: str = "nonproduction") -> dict[str, Any]:
    """Simulate container eviction & node compute/IOPS saturation in non-production targets."""
    _guard_nonprod_scope(environment_kind)
    return set_sandbox_faults({"container_node_drain": active})


def reset_sandbox() -> dict[str, Any]:
    toxiproxy_url = os.getenv("UACRF_TOXIPROXY_URL", "").strip()
    if toxiproxy_url:
        _clear_optional_toxiproxy(ensure_safe_target(toxiproxy_url))
    resp = httpx.post(f"{base_sandbox_url()}/admin/reset", timeout=5.0)
    resp.raise_for_status()
    return resp.json()


def _sync_optional_toxiproxy(toxiproxy_url: str, updates: dict[str, Any]) -> None:
    """When Toxiproxy container is active, mirror latency/packet-loss/DNS/timeout toxics on proxy `uacrf_target`."""
    proxy = f"{toxiproxy_url}/proxies/uacrf_target/toxics"
    try:
        if updates.get("redis_latency_ms", 0) > 0:
            httpx.post(
                proxy,
                json={
                    "name": "chaos_latency",
                    "type": "latency",
                    "stream": "downstream",
                    "attributes": {"latency": int(updates["redis_latency_ms"]), "jitter": 25},
                },
                timeout=3.0,
            )
        if updates.get("network_partition_loss") is True:
            httpx.post(
                proxy,
                json={
                    "name": "chaos_network_loss",
                    "type": "slicer",
                    "stream": "downstream",
                    "attributes": {"average_size": 128, "size_variation": 64, "delay": 450},
                },
                timeout=3.0,
            )
        if updates.get("dns_degradation") is True:
            httpx.post(
                proxy,
                json={"name": "chaos_dns_timeout", "type": "timeout", "stream": "downstream", "attributes": {"timeout": 250}},
                timeout=3.0,
            )
        if updates.get("telemetry_blackout") is True:
            httpx.post(
                proxy,
                json={"name": "chaos_blackout", "type": "timeout", "stream": "downstream", "attributes": {"timeout": 100}},
                timeout=3.0,
            )
        if (
            updates.get("telemetry_blackout") is False
            or updates.get("network_partition_loss") is False
            or updates.get("dns_degradation") is False
            or updates.get("redis_latency_ms") == 0
        ):
            _clear_optional_toxiproxy(toxiproxy_url)
    except httpx.HTTPError:
        # Sandbox mode continues even when external Toxiproxy admin port is not started
        pass


def _clear_optional_toxiproxy(toxiproxy_url: str) -> None:
    for toxic_name in ("chaos_latency", "chaos_blackout", "chaos_network_loss", "chaos_dns_timeout"):
        try:
            httpx.delete(f"{toxiproxy_url}/proxies/uacrf_target/toxics/{toxic_name}", timeout=2.0)
        except httpx.HTTPError:
            pass
