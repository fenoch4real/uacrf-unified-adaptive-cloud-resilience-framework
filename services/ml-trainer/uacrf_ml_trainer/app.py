from __future__ import annotations

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from .config import ALLOWED_BACKENDS, TrainerSettings, validate_dataset_ref
from .features import FEATURE_COLUMNS
from .keras_ray_pipeline import run_distributed_keras_ray_training
from .serve_deployment import deploy_shadow_model, predict_via_ray_serve

app = FastAPI(
    title="UACRF Optional Keras 3 + Ray (Data / Train / Serve) ML Service",
    version="1.1.0",
    description="Toggle-gated Ray Data preprocessing, Ray Train + Keras 3 training, and Ray Serve SHADOW inference.",
)


class TrainJobRequest(BaseModel):
    tenant_id: str
    environment_id: str
    model_name: str = Field(min_length=2, max_length=120)
    model_version: str = Field(min_length=1, max_length=60)
    dataset_ref: str = Field(min_length=4, max_length=200)
    keras_backend: str = Field(default="torch")
    ray_workers: int = Field(default=2, ge=1, le=8)
    epochs: int = Field(default=12, ge=1, le=100)
    tune_samples: int = Field(default=2, ge=1, le=8)
    deploy_to_serve: bool = Field(default=True)


class TrainJobResponse(BaseModel):
    model_name: str
    model_version: str
    framework: str
    training_dataset_ref: str
    data_source_kind: str
    calibration_brier: float
    fairness_gap: float
    drift_score: float
    ray_version: str
    keras_version: str
    ray_workers: int
    ray_data_train_rows: int
    ray_data_val_rows: int
    tune_trials: int
    tuned_learning_rate: float
    tuned_hidden_units: int
    ray_serve_route: str | None
    ray_serve_status: str
    loss_final: float
    checkpoint_uri: str
    promotion_stage: str = "SHADOW"


class ServeDeployRequest(BaseModel):
    model_name: str = Field(min_length=2, max_length=120)
    model_version: str = Field(min_length=1, max_length=60)
    keras_backend: str = Field(default="torch")
    checkpoint_uri: str = Field(min_length=4)


class ShadowPredictRequest(BaseModel):
    model_name: str = Field(min_length=2, max_length=120)
    features: dict[str, float] = Field(
        default_factory=lambda: {col: 0.25 for col in FEATURE_COLUMNS}
    )


def _require_enabled() -> TrainerSettings:
    settings = TrainerSettings.from_env()
    if not settings.enabled:
        raise HTTPException(
            status_code=403,
            detail="ML_TRAINING_DISABLED: Set UACRF_ML_TRAINING_ENABLED=true and enable tenant policy toggle first.",
        )
    return settings


@app.get("/health")
def health() -> dict[str, object]:
    settings = TrainerSettings.from_env()
    return {
        "status": "UP",
        "mlTrainingEnabled": settings.enabled,
        "requireLiveDataset": settings.require_live_dataset,
        "datasetBaseUriConfigured": settings.dataset_base_uri is not None,
        "telemetryDbConfigured": settings.telemetry_db_url is not None,
        "kerasBackend": settings.keras_backend,
        "defaultRayWorkers": settings.default_num_workers,
        "rayModules": ["ray.data", "ray.tune", "ray.train", "ray.serve"],
    }


@app.post("/v1/train", response_model=TrainJobResponse)
def train_model(req: TrainJobRequest) -> TrainJobResponse:
    settings = _require_enabled()

    backend = req.keras_backend.strip().lower()
    if backend not in ALLOWED_BACKENDS:
        raise HTTPException(
            status_code=400,
            detail=f"Unsupported keras_backend '{backend}'. Allowed: {ALLOWED_BACKENDS}.",
        )

    try:
        validate_dataset_ref(req.dataset_ref)
        workers = min(req.ray_workers, settings.max_workers)
        result = run_distributed_keras_ray_training(
            model_name=req.model_name,
            model_version=req.model_version,
            dataset_ref=req.dataset_ref,
            tenant_id=req.tenant_id,
            environment_id=req.environment_id,
            keras_backend=backend,
            num_workers=workers,
            epochs=req.epochs,
            ray_address=settings.ray_address,
            artifact_dir=settings.artifact_dir,
            tune_samples=req.tune_samples,
            deploy_to_serve=req.deploy_to_serve,
            require_live_dataset=settings.require_live_dataset,
            dataset_base_uri=settings.dataset_base_uri,
            telemetry_db_url=settings.telemetry_db_url,
            telemetry_sql_table=settings.telemetry_sql_table,
        )
    except ValueError as ex:
        raise HTTPException(status_code=422, detail=str(ex)) from ex

    return TrainJobResponse(
        model_name=result.model_name,
        model_version=result.model_version,
        framework=result.framework,
        training_dataset_ref=result.training_dataset_ref,
        data_source_kind=result.data_source_kind,
        calibration_brier=result.calibration_brier,
        fairness_gap=result.fairness_gap,
        drift_score=result.drift_score,
        ray_version=result.ray_version,
        keras_version=result.keras_version,
        ray_workers=result.ray_workers,
        ray_data_train_rows=result.ray_data_train_rows,
        ray_data_val_rows=result.ray_data_val_rows,
        tune_trials=result.tune_trials,
        tuned_learning_rate=result.tuned_learning_rate,
        tuned_hidden_units=result.tuned_hidden_units,
        ray_serve_route=result.ray_serve_route,
        ray_serve_status=result.ray_serve_status,
        loss_final=result.loss_final,
        checkpoint_uri=result.checkpoint_uri,
        promotion_stage="SHADOW",
    )


@app.post("/v1/serve/deploy")
def deploy_model(req: ServeDeployRequest) -> dict[str, object]:
    _require_enabled()
    backend = req.keras_backend.strip().lower()
    if backend not in ALLOWED_BACKENDS:
        raise HTTPException(status_code=400, detail=f"Unsupported keras_backend '{backend}'.")
    route_prefix, _ = deploy_shadow_model(
        model_name=req.model_name,
        model_version=req.model_version,
        keras_backend=backend,
        checkpoint_uri=req.checkpoint_uri,
    )
    return {
        "model_name": req.model_name,
        "model_version": req.model_version,
        "ray_serve_route": route_prefix,
        "ray_serve_status": "SERVING_SHADOW",
    }


@app.post("/v1/serve/predict")
def predict_shadow(req: ShadowPredictRequest) -> dict[str, object]:
    _require_enabled()
    try:
        return predict_via_ray_serve(req.model_name, req.features)
    except Exception as ex:
        raise HTTPException(
            status_code=404,
            detail=f"RAY_SERVE_UNAVAILABLE: Model '{req.model_name}' not deployed on Ray Serve ({ex}).",
        ) from ex
