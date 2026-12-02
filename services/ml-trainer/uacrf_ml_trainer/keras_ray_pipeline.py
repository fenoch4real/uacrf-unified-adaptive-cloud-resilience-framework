from __future__ import annotations

import os
from dataclasses import dataclass
from typing import Any

import numpy as np

from .config import ALLOWED_BACKENDS
from .features import FEATURE_COLUMNS, compute_empirical_metrics, dataset_sha256, prepare_telemetry_windows


@dataclass(frozen=True)
class TrainingResult:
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


def _build_keras_forecaster(input_dim: int = len(FEATURE_COLUMNS), backend: str = "torch"):
    """Construct a multi-backend Keras 3 calibrated binary anomaly/outage forecaster."""
    if backend not in ALLOWED_BACKENDS:
        raise ValueError(f"Unsupported Keras backend '{backend}'.")
    os.environ["KERAS_BACKEND"] = backend
    import keras  # Keras 3 (>=3.15.1)

    inputs = keras.Input(shape=(input_dim,), name="telemetry_window")
    h1 = keras.layers.Dense(32, activation="gelu", name="dense_resilience_1")(inputs)
    h2 = keras.layers.Dense(16, activation="gelu", name="dense_resilience_2")(h1)
    out = keras.layers.Dense(1, activation="sigmoid", name="incident_probability")(h2)

    model = keras.Model(inputs=inputs, outputs=out, name="uacrf_keras3_resilience_forecaster")
    model.compile(
        optimizer=keras.optimizers.Adam(learning_rate=0.02),
        loss="binary_crossentropy",
        metrics=["accuracy"],
    )
    return keras, model


def run_distributed_keras_ray_training(
    *,
    model_name: str,
    model_version: str,
    dataset_ref: str,
    keras_backend: str = "torch",
    num_workers: int = 2,
    epochs: int = 12,
    ray_address: str | None = None,
    artifact_dir: str = "/tmp/uacrf-ml-artifacts",
    seed: int = 42,
) -> TrainingResult:
    """
    Execute distributed Keras 3 training orchestrated with Ray (`ray.data` + `ray.train`).

    Uses Ray 2.60+ distributed worker execution (`ScalingConfig` + `ray.train`) and
    Keras 3 multi-backend neural training, producing calibrated holdout metrics ready
    for UACRF S08 Model Card registration in `SHADOW` stage.
    """
    import ray
    from ray import train as ray_train
    from ray.train import ScalingConfig
    from ray.train.torch import TorchTrainer

    os.makedirs(artifact_dir, exist_ok=True)
    # Disable Ray local HOME token persistence unless explicitly configured and ensure Ray workers find uacrf_ml_trainer
    os.environ.setdefault("RAY_AUTH_MODE", "disabled")
    pkg_parent = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    data = prepare_telemetry_windows(seed=seed, num_samples=512)
    effective_dataset_ref = f"{dataset_ref}#{dataset_sha256(data['x_train'], data['y_train'])}"

    # Verify Ray Data sharding works over telemetry windows
    ray_init_kwargs: dict[str, Any] = {
        "ignore_reinit_error": True,
        "runtime_env": {
            "env_vars": {
                "PYTHONPATH": pkg_parent,
                "RAY_AUTH_MODE": os.environ["RAY_AUTH_MODE"],
                "KERAS_BACKEND": keras_backend,
            }
        },
    }
    if ray_address:
        ray_init_kwargs["address"] = ray_address
    else:
        ray_init_kwargs["num_cpus"] = max(2, num_workers)
    if not ray.is_initialized():
        ray.init(**ray_init_kwargs)

    ds = ray.data.from_numpy(data["x_train"])
    _ = ds.count()

    x_train = data["x_train"]
    y_train = data["y_train"]
    x_val = data["x_val"]
    y_val = data["y_val"]
    subgroup_val = data["subgroup_val"]
    baseline_drift = float(data["baseline_drift"][0])

    # Run distributed Ray Train worker loop when using PyTorch backend (Ray Train TorchTrainer),
    # or Ray remote worker when using JAX/TensorFlow Keras 3 backends.
    if keras_backend == "torch":

        def train_loop_per_worker(config: dict[str, Any]) -> dict[str, Any]:
            import tempfile
            import torch
            from ray.train import Checkpoint

            os.environ["KERAS_BACKEND"] = "torch"
            keras_mod, model = _build_keras_forecaster(
                input_dim=x_train.shape[1], backend="torch"
            )
            torch.manual_seed(config["seed"])

            # Partition shard across Ray Train world size
            ctx = ray_train.get_context()
            rank = ctx.get_world_rank()
            world_size = ctx.get_world_size()
            x_shard = x_train[rank::world_size]
            y_shard = y_train[rank::world_size]

            history = model.fit(
                x_shard,
                y_shard,
                epochs=config["epochs"],
                batch_size=32,
                verbose=0,
            )
            val_preds = model.predict(x_val, verbose=0).ravel()
            metrics = compute_empirical_metrics(y_val, val_preds, subgroup_val, baseline_drift)
            loss_val = float(history.history["loss"][-1])

            ckpt_path = os.path.join(
                config["artifact_dir"], f"{config['model_name']}-{config['model_version']}.keras"
            )
            with tempfile.TemporaryDirectory() as ckpt_dir:
                local_ckpt = os.path.join(ckpt_dir, "model.keras")
                model.save(local_ckpt)
                if rank == 0:
                    model.save(ckpt_path)

                payload = {
                    "loss": loss_val,
                    "calibration_brier": metrics["calibration_brier"],
                    "fairness_gap": metrics["fairness_gap"],
                    "drift_score": metrics["drift_score"],
                    "keras_version": str(keras_mod.__version__),
                    "checkpoint_uri": ckpt_path,
                }
                ray_train.report(payload, checkpoint=Checkpoint.from_directory(ckpt_dir))
                return payload

        trainer = TorchTrainer(
            train_loop_per_worker=train_loop_per_worker,
            train_loop_config={
                "epochs": epochs,
                "seed": seed,
                "artifact_dir": artifact_dir,
                "model_name": model_name,
                "model_version": model_version,
            },
            scaling_config=ScalingConfig(num_workers=max(1, num_workers), use_gpu=False),
        )
        result = trainer.fit()
        metrics_out = result.metrics or result.return_value or {}
        if not metrics_out:
            raise RuntimeError(f"Ray TorchTrainer finished without metrics: error={result.error}")
        keras_ver = str(metrics_out.get("keras_version", "3.x"))
        loss_final = round(float(metrics_out["loss"]), 4)
        brier = float(metrics_out["calibration_brier"])
        fairness = float(metrics_out["fairness_gap"])
        drift = float(metrics_out["drift_score"])
        ckpt_uri = str(metrics_out["checkpoint_uri"])
    else:

        @ray.remote
        def train_remote_keras_worker(backend: str, ep: int) -> dict[str, Any]:
            keras_mod, model = _build_keras_forecaster(
                input_dim=x_train.shape[1], backend=backend
            )
            history = model.fit(x_train, y_train, epochs=ep, batch_size=32, verbose=0)
            val_preds = model.predict(x_val, verbose=0).ravel()
            metrics = compute_empirical_metrics(y_val, val_preds, subgroup_val, baseline_drift)
            ckpt_path = os.path.join(artifact_dir, f"{model_name}-{model_version}.keras")
            model.save(ckpt_path)
            return {
                "loss": float(history.history["loss"][-1]),
                "keras_version": str(keras_mod.__version__),
                "checkpoint_uri": ckpt_path,
                **metrics,
            }

        out = ray.get(train_remote_keras_worker.remote(keras_backend, epochs))
        keras_ver = str(out["keras_version"])
        loss_final = round(float(out["loss"]), 4)
        brier = float(out["calibration_brier"])
        fairness = float(out["fairness_gap"])
        drift = float(out["drift_score"])
        ckpt_uri = str(out["checkpoint_uri"])

    return TrainingResult(
        model_name=model_name,
        model_version=model_version,
        framework=f"Keras {keras_ver} ({keras_backend}) + Ray {ray.__version__}",
        training_dataset_ref=effective_dataset_ref,
        calibration_brier=brier,
        fairness_gap=fairness,
        drift_score=drift,
        ray_version=str(ray.__version__),
        keras_version=keras_ver,
        ray_workers=num_workers,
        loss_final=loss_final,
        checkpoint_uri=ckpt_uri,
    )
