from __future__ import annotations

from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, Field

from .config import ALLOWED_BACKENDS, TrainerSettings, validate_dataset_ref
from .keras_ray_pipeline import run_distributed_keras_ray_training

app = FastAPI(
    title="UACRF Optional Keras 3 + Ray ML Trainer",
    version="1.0.0",
    description="Toggle-gated distributed anomaly/outage training sidecar feeding UACRF S08 SHADOW Model Cards.",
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


class TrainJobResponse(BaseModel):
    model_name: str
    model_version: str
    framework: str
    training_dataset_ref: str
    calibration_brier: float
    fairness_gap: float
    drift_score: float
    ray_version: str
    keras_version: str
    ray_workers: int
    loss_final: float
    checkpoint_uri: str
    promotion_stage: str = "SHADOW"


@app.get("/health")
def health() -> dict[str, object]:
    settings = TrainerSettings.from_env()
    return {
        "status": "UP",
        "mlTrainingEnabled": settings.enabled,
        "kerasBackend": settings.keras_backend,
        "defaultRayWorkers": settings.default_num_workers,
    }


@app.post("/v1/train", response_model=TrainJobResponse)
def train_model(req: TrainJobRequest) -> TrainJobResponse:
    settings = TrainerSettings.from_env()
    if not settings.enabled:
        raise HTTPException(
            status_code=403,
            detail="ML_TRAINING_DISABLED: Set UACRF_ML_TRAINING_ENABLED=true and enable tenant policy toggle first.",
        )

    backend = req.keras_backend.strip().lower()
    if backend not in ALLOWED_BACKENDS:
        raise HTTPException(
            status_code=400,
            detail=f"Unsupported keras_backend '{backend}'. Allowed: {ALLOWED_BACKENDS}.",
        )

    try:
        validate_dataset_ref(req.dataset_ref)
    except ValueError as ex:
        raise HTTPException(status_code=422, detail=str(ex)) from ex

    workers = min(req.ray_workers, settings.max_workers)
    result = run_distributed_keras_ray_training(
        model_name=req.model_name,
        model_version=req.model_version,
        dataset_ref=req.dataset_ref,
        keras_backend=backend,
        num_workers=workers,
        epochs=req.epochs,
        ray_address=settings.ray_address,
        artifact_dir=settings.artifact_dir,
    )
    return TrainJobResponse(
        model_name=result.model_name,
        model_version=result.model_version,
        framework=result.framework,
        training_dataset_ref=result.training_dataset_ref,
        calibration_brier=result.calibration_brier,
        fairness_gap=result.fairness_gap,
        drift_score=result.drift_score,
        ray_version=result.ray_version,
        keras_version=result.keras_version,
        ray_workers=result.ray_workers,
        loss_final=result.loss_final,
        checkpoint_uri=result.checkpoint_uri,
        promotion_stage="SHADOW",
    )
