import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from uacrf_tfplan_parser import analyze_tfplan  # noqa: E402


TENANT = "11111111-1111-7111-8111-111111111111"
ENV = "22222222-2222-7222-8222-222222222223"


def test_detects_single_region_kms_shared_idp_and_unhealthy_dns():
    tfplan = {
        "planned_values": {
            "root_module": {
                "resources": [
                    {
                        "address": "aws_ecs_service.checkout_east",
                        "type": "aws_ecs_service",
                        "values": {"region": "us-east-1"},
                    },
                    {
                        "address": "aws_ecs_service.checkout_west",
                        "type": "aws_ecs_service",
                        "values": {"region": "us-west-2"},
                    },
                    {
                        "address": "aws_kms_key.shared_cmk",
                        "type": "aws_kms_key",
                        "values": {"region": "us-east-1", "multi_region": False},
                    },
                    {
                        "address": "aws_iam_openid_connect_provider.corp_idp",
                        "type": "aws_iam_openid_connect_provider",
                        "values": {},
                    },
                    {
                        "address": "aws_route53_record.api_dns",
                        "type": "aws_route53_record",
                        "values": {"name": "api.example.com"},
                    },
                ]
            }
        }
    }
    out = analyze_tfplan(tfplan, TENANT, ENV, "urn:uacrf:svc:checkout", "PRODUCTION", 99.95)
    summary = out["summary"]
    payload = out["payload"]
    assert summary["regionsObserved"] == ["us-east-1", "us-west-2"]
    assert payload["multiRegionRequired"] is True
    assert payload["runbookCertified"] is False
    details = {r["kind"]: r["sharedAcrossRegions"] for r in summary["sharedResourceDetails"]}
    assert details["KMS_KEY"] is True
    assert details["IDP"] is True
    assert details["DNS"] is True
    assert any(s.startswith("KMS_KEY:") for s in payload["sharedResources"])
    assert len(summary["findings"]) == 3


def test_allows_multi_region_kms_and_healthchecked_dns_without_shared_kms_trap():
    tfplan = {
        "planned_values": {
            "root_module": {
                "resources": [
                    {
                        "address": "aws_ecs_service.checkout_east",
                        "type": "aws_ecs_service",
                        "values": {"region": "us-east-1"},
                    },
                    {
                        "address": "aws_kms_replica_key.checkout_mrk",
                        "type": "aws_kms_replica_key",
                        "values": {"region": "us-east-1"},
                    },
                    {
                        "address": "aws_route53_record.api_failover",
                        "type": "aws_route53_record",
                        "values": {"health_check_id": "hc-12345"},
                    },
                ]
            }
        }
    }
    out = analyze_tfplan(tfplan, TENANT, ENV, "urn:uacrf:svc:checkout", "PRODUCTION", 99.9)
    assert out["summary"]["findings"] == []
    assert out["payload"]["runbookCertified"] is True
