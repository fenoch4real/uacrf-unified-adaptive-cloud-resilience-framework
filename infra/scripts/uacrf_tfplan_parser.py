#!/usr/bin/env python3
"""
UACRF Shift-Left Terraform tfplan.json Analyzer.

Parses `terraform show -json <plan.bin>` output into a canonical P5/OPA release gate payload
matching `POST /v1/policy/ci-gate`, catching shared-fate IdP, KMS, DNS, and single-region
failover traps pre-merge without needing cloud deployment.
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
from pathlib import Path
from typing import Any


IDENTITY_TYPES = {
    "aws_iam_openid_connect_provider",
    "aws_iam_saml_provider",
    "aws_cognito_user_pool",
    "google_iam_workload_identity_pool",
    "azuread_service_principal",
    "azurerm_user_assigned_identity",
}

KMS_TYPES = {
    "aws_kms_key",
    "aws_kms_replica_key",
    "google_kms_crypto_key",
    "azurerm_key_vault",
    "azurerm_key_vault_key",
}

DNS_TYPES = {
    "aws_route53_zone",
    "aws_route53_record",
    "google_dns_managed_zone",
    "google_dns_record_set",
    "azurerm_dns_zone",
    "azurerm_private_dns_zone",
}

WORKLOAD_TYPES = {
    "aws_ecs_service",
    "aws_eks_cluster",
    "aws_lambda_function",
    "aws_rds_cluster",
    "aws_db_instance",
    "google_cloud_run_v2_service",
    "google_container_cluster",
    "google_sql_database_instance",
    "azurerm_kubernetes_cluster",
    "azurerm_cosmosdb_account",
}


def _collect_resources(module_obj: dict[str, Any] | None) -> list[dict[str, Any]]:
    if not isinstance(module_obj, dict):
        return []
    found = list(module_obj.get("resources") or [])
    for child in module_obj.get("child_modules") or []:
        found.extend(_collect_resources(child))
    return found


def _infer_region(res: dict[str, Any]) -> str | None:
    vals = res.get("values") or {}
    for key in ("region", "location", "availability_zone"):
        v = vals.get(key)
        if isinstance(v, str) and v.strip():
            return v.strip()
    arn = vals.get("arn") or vals.get("id") or ""
    if isinstance(arn, str):
        m = re.search(r":([a-z]{2}-[a-z]+-\d):", arn)
        if m:
            return m.group(1)
    return None


def _is_multi_region_kms(res: dict[str, Any]) -> bool:
    rtype = str(res.get("type") or "")
    vals = res.get("values") or {}
    if rtype == "aws_kms_replica_key" or bool(vals.get("multi_region")):
        return True
    if rtype == "google_kms_crypto_key":
        # global/multi-region key rings imply multi-region availability
        kr = str(vals.get("key_ring") or "")
        return "/locations/global/" in kr or "/locations/us/" in kr or "/locations/eur" in kr
    return False


def analyze_tfplan(
    plan: dict[str, Any],
    tenant_id: str,
    environment_id: str,
    service_canonical_id: str,
    environment_kind: str = "PRODUCTION",
    slo_target: float = 99.9,
) -> dict[str, Any]:
    root = (plan.get("planned_values") or {}).get("root_module")
    resources = _collect_resources(root)

    # Also include creating/updating resource_changes if planned_values lacked values
    if not resources:
        for rc in plan.get("resource_changes") or []:
            actions = (rc.get("change") or {}).get("actions") or []
            if "delete" in actions and "create" not in actions:
                continue
            after = (rc.get("change") or {}).get("after") or {}
            resources.append(
                {
                    "address": rc.get("address"),
                    "type": rc.get("type"),
                    "name": rc.get("name"),
                    "values": after if isinstance(after, dict) else {},
                }
            )

    regions: set[str] = set()
    declared_deps: list[str] = []
    shared_resources: list[dict[str, Any]] = []
    findings: list[str] = []

    workloads = [r for r in resources if str(r.get("type") or "") in WORKLOAD_TYPES]
    for r in workloads:
        reg = _infer_region(r)
        if reg:
            regions.add(reg)
        addr = str(r.get("address") or r.get("name") or "workload")
        declared_deps.append(f"urn:uacrf:tf:{addr}")

    # Require multi-region resilience whenever production workloads span >1 region OR 1+ prod workload exists
    multi_region_required = environment_kind.upper() in ("PRODUCTION", "REGULATED") and (
        len(regions) >= 1 or len(workloads) >= 2
    )

    for r in resources:
        rtype = str(r.get("type") or "")
        addr = str(r.get("address") or r.get("name") or rtype)
        vals = r.get("values") or {}
        reg = _infer_region(r) or "global"
        cid = f"urn:uacrf:tf:{rtype}:{addr}"

        if rtype in KMS_TYPES:
            multi = _is_multi_region_kms(r)
            shared = (not multi) and len(regions) > 1 or bool(vals.get("tags", {}).get("SharedAcrossRegions"))
            if not multi and environment_kind.upper() in ("PRODUCTION", "REGULATED"):
                # Single-region KMS backing production multi-region workloads is a classic P5 shared-fate trap
                shared = True
                findings.append(f"SINGLE_REGION_KMS:{addr} ({reg}) creates cross-region failover dependency")
            shared_resources.append(
                {
                    "canonicalId": cid,
                    "kind": "KMS_KEY",
                    "sharedAcrossRegions": shared or len(regions) > 1,
                    "region": reg,
                    "multiRegion": multi,
                }
            )
            declared_deps.append(cid)

        elif rtype in IDENTITY_TYPES:
            shared_idp = bool(vals.get("tags", {}).get("SingleControlPlane", True))
            if environment_kind.upper() in ("PRODUCTION", "REGULATED"):
                findings.append(f"SHARED_IDP:{addr} represents a shared control-plane authentication dependency")
            shared_resources.append(
                {
                    "canonicalId": cid,
                    "kind": "IDP",
                    "sharedAcrossRegions": shared_idp,
                    "region": reg,
                }
            )
            declared_deps.append(cid)

        elif rtype in DNS_TYPES:
            has_health_check = bool(vals.get("health_check_id") or vals.get("failover_routing_policy"))
            shared_dns = not has_health_check and environment_kind.upper() in ("PRODUCTION", "REGULATED")
            if shared_dns:
                findings.append(f"DNS_WITHOUT_FAILOVER_HEALTHCHECK:{addr} lacks independent health-checked failover routing")
            shared_resources.append(
                {
                    "canonicalId": cid,
                    "kind": "DNS",
                    "sharedAcrossRegions": shared_dns,
                    "region": reg,
                    "healthChecked": has_health_check,
                }
            )
            declared_deps.append(cid)

    # Deduplicate cleanly preserving order
    declared_deps = list(dict.fromkeys(declared_deps))
    blast_radius = max(1, len(shared_resources) if shared_resources else len(workloads))

    payload = {
        "tenantId": tenant_id,
        "environmentId": environment_id,
        "serviceCanonicalId": service_canonical_id,
        "environmentKind": environment_kind.upper(),
        "declaredDependencies": declared_deps,
        "sharedResources": [
            f"{s['kind']}:{s['canonicalId']}"
            for s in shared_resources
            if s.get("sharedAcrossRegions")
        ],
        "multiRegionRequired": multi_region_required,
        "reversible": True,
        "blastRadiusCount": min(blast_radius, 10),
        "runbookCertified": environment_kind.upper() != "PRODUCTION" or len(findings) == 0,
        "proposedSloTargetPct": slo_target,
    }
    return {
        "payload": payload,
        "summary": {
            "resourcesScanned": len(resources),
            "workloadsFound": len(workloads),
            "regionsObserved": sorted(regions),
            "sharedResourcesCount": len(shared_resources),
            "sharedResourceDetails": shared_resources,
            "findings": findings,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Analyze Terraform tfplan.json for UACRF CI Gate")
    parser.add_argument("--tfplan", required=True, help="Path to terraform show -json output")
    parser.add_argument("--tenant-id", default=os.getenv("UACRF_TENANT_ID", "11111111-1111-7111-8111-111111111111"))
    parser.add_argument("--environment-id", default=os.getenv("UACRF_ENV_ID", "22222222-2222-7222-8222-222222222223"))
    parser.add_argument("--service-id", default=os.getenv("UACRF_SERVICE_ID", "urn:uacrf:svc:checkout"))
    parser.add_argument("--env-kind", default=os.getenv("UACRF_ENV_KIND", "PRODUCTION"))
    parser.add_argument("--slo-target", type=float, default=float(os.getenv("UACRF_SLO_TARGET", "99.9")))
    parser.add_argument("--offline-verify", action="store_true", help="Exit non-zero if local P5 shared-fate traps exist without calling EDGE01")
    args = parser.parse_args()

    raw = json.loads(Path(args.tfplan).read_text(encoding="utf-8"))
    result = analyze_tfplan(
        raw,
        tenant_id=args.tenant_id,
        environment_id=args.environment_id,
        service_canonical_id=args.service_id,
        environment_kind=args.env_kind,
        slo_target=args.slo_target,
    )
    print(json.dumps(result, indent=2))
    if args.offline_verify and result["summary"]["findings"]:
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
