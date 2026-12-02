from __future__ import annotations

from fastapi.testclient import TestClient

from uacrf_ml_trainer.app import app
from uacrf_ml_trainer.keras_ray_pipeline import run_distributed_keras_ray_training
from uacrf_ml_trainer.serve_deployment import predict_via_ray_serve


def test_training_endpoint_fails_closed_when_toggle_off(monkeypatch) -> None:
    monkeypatch.setenv("UACRF_ML_TRAINING_ENABLED", "false")
    client = TestClient(app)
    resp = client.post(
        "/v1/train",
        json={
            "tenant_id": "11111111-1111-7111-8111-111111111111",
            "environment_id": "22222222-2222-7222-8222-222222222222",
            "model_name": "checkout-outage-forecaster",
            "model_version": "v1.0",
            "dataset_ref": "dataset://verified-telemetry-q4",
            "keras_backend": "torch",
            "ray_workers": 2,
            "epochs": 4,
        },
    )
    assert resp.status_code == 403
    assert "ML_TRAINING_DISABLED" in resp.json()["detail"]

    pred_resp = client.post(
        "/v1/serve/predict",
        json={"model_name": "checkout-outage-forecaster", "features": {"app_error_burn": 0.9}},
    )
    assert pred_resp.status_code == 403


def test_training_rejects_synthetic_fallback_dataset(monkeypatch) -> None:
    monkeypatch.setenv("UACRF_ML_TRAINING_ENABLED", "true")
    client = TestClient(app)
    resp = client.post(
        "/v1/train",
        json={
            "tenant_id": "11111111-1111-7111-8111-111111111111",
            "environment_id": "22222222-2222-7222-8222-222222222222",
            "model_name": "bad-model",
            "model_version": "v0.1",
            "dataset_ref": "dataset://synthetic_fallback_sample",
            "keras_backend": "torch",
            "ray_workers": 1,
            "epochs": 2,
        },
    )
    assert resp.status_code == 422
    assert "SYNTHETIC_FALLBACK_FORBIDDEN" in resp.json()["detail"]


def test_ray_data_tune_train_keras3_and_ray_serve_end_to_end(tmp_path) -> None:
    result = run_distributed_keras_ray_training(
        model_name="checkout-outage-forecaster",
        model_version="v1.0",
        dataset_ref="dataset://verified-telemetry-q4",
        keras_backend="torch",
        num_workers=2,
        epochs=18,
        artifact_dir=str(tmp_path),
        tune_samples=2,
        deploy_to_serve=True,
    )
    assert result.keras_version.startswith("3.")
    assert "[Data/Tune/Train/Serve]" in result.framework
    assert result.ray_data_train_rows > 300
    assert result.ray_data_val_rows > 100
    assert result.tune_trials == 2
    assert result.tuned_hidden_units in (24, 32)
    assert result.ray_serve_status == "SERVING_SHADOW"
    assert result.ray_serve_route == "/serve/checkout-outage-forecaster"
    assert 0.0 <= result.calibration_brier <= 0.15
    assert 0.0 <= result.fairness_gap <= 0.10
    assert 0.0 <= result.drift_score <= 0.25
    assert result.training_dataset_ref.startswith("dataset://verified-telemetry-q4#sha256:")

    # Score live telemetry through Ray Serve DeploymentHandle
    high_stress_pred = predict_via_ray_serve(
        "checkout-outage-forecaster",
        {
            "infra_cpu_sat": 0.92,
            "infra_net_loss": 0.85,
            "platform_dlq_norm": 0.80,
            "app_error_burn": 0.95,
            "data_pool_sat": 0.90,
            "ai_subgroup_drift": 0.75,
            "graph_blast_radius_norm": 0.80,
            "upstream_anomaly_rate": 0.85,
        },
    )
    assert high_stress_pred["mode"] == "SHADOW_NON_AUTHORITATIVE"
    assert high_stress_pred["incident_probability"] > 0.50


def test_http_train_and_ray_serve_predict_when_enabled(monkeypatch, tmp_path) -> None:
    monkeypatch.setenv("UACRF_ML_TRAINING_ENABLED", "true")
    monkeypatch.setenv("UACRF_ML_ARTIFACT_DIR", str(tmp_path))
    client = TestClient(app)

    resp = client.post(
        "/v1/train",
        json={
            "tenant_id": "11111111-1111-7111-8111-111111111111",
            "environment_id": "22222222-2222-7222-8222-222222222222",
            "model_name": "api-anomaly-detector",
            "model_version": "v2.0",
            "dataset_ref": "dataset://verified-prod-windows",
            "keras_backend": "torch",
            "ray_workers": 1,
            "epochs": 10,
            "deploy_to_serve": True,
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["promotion_stage"] == "SHADOW"
    assert body["ray_serve_status"] == "SERVING_SHADOW"
    assert body["ray_data_train_rows"] > 300

    pred_resp = client.post(
        "/v1/serve/predict",
        json={
            "model_name": "api-anomaly-detector",
            "features": {
                "infra_cpu_sat": 0.10,
                "infra_net_loss": 0.05,
                "platform_dlq_norm": 0.02,
                "app_error_burn": 0.04,
                "data_pool_sat": 0.12,
                "ai_subgroup_drift": 0.01,
                "graph_blast_radius_norm": 0.10,
                "upstream_anomaly_rate": 0.05,
            },
        },
    )
    assert pred_resp.status_code == 200
    pred_body = pred_resp.json()
    assert pred_body["mode"] == "SHADOW_NON_AUTHORITATIVE"
    assert 0.0 <= pred_body["incident_probability"] <= 1.0
