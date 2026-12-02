from __future__ import annotations

from fastapi.testclient import TestClient

from uacrf_ml_trainer.app import app
from uacrf_ml_trainer.keras_ray_pipeline import run_distributed_keras_ray_training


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


def test_keras3_and_ray_training_produces_calibrated_shadow_candidate(tmp_path) -> None:
    result = run_distributed_keras_ray_training(
        model_name="checkout-outage-forecaster",
        model_version="v1.0",
        dataset_ref="dataset://verified-telemetry-q4",
        keras_backend="torch",
        num_workers=2,
        epochs=15,
        artifact_dir=str(tmp_path),
    )
    assert result.keras_version.startswith("3.")
    assert "Ray" in result.framework
    assert 0.0 <= result.calibration_brier <= 0.15
    assert 0.0 <= result.fairness_gap <= 0.10
    assert 0.0 <= result.drift_score <= 0.25
    assert result.training_dataset_ref.startswith("dataset://verified-telemetry-q4#sha256:")


def test_http_train_endpoint_returns_shadow_payload_when_enabled(monkeypatch, tmp_path) -> None:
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
            "epochs": 6,
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["promotion_stage"] == "SHADOW"
    assert "Keras 3." in body["framework"]
    assert "Ray" in body["framework"]
