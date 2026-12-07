from __future__ import annotations

import os
from dataclasses import dataclass
from typing import Any

import numpy as np

from .config import ALLOWED_BACKENDS
from .features import FEATURE_COLUMNS, compute_empirical_metrics, dataset_sha256, load_telemetry_windows
from .serve_deployment import deploy_shadow_model


@dataclass(frozen=True)
class TrainingResult:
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


def _build_keras_forecaster(
    input_dim: int = len(FEATURE_COLUMNS),
    backend: str = "torch",
    hidden_units: int = 32,
    learning_rate: float = 0.02,
):
    """Construct a multi-backend Keras 3 calibrated binary anomaly/outage forecaster."""
    if backend not in ALLOWED_BACKENDS:
        raise ValueError(f"Unsupported Keras backend '{backend}'.")
    os.environ["KERAS_BACKEND"] = backend
    import keras  # Keras 3 (>=3.15.1)

    inputs = keras.Input(shape=(input_dim,), name="telemetry_window")
    h1 = keras.layers.Dense(hidden_units, activation="gelu", name="dense_resilience_1")(inputs)
    h2 = keras.layers.Dense(max(8, hidden_units // 2), activation="gelu", name="dense_resilience_2")(h1)
    out = keras.layers.Dense(1, activation="sigmoid", name="incident_probability")(h2)

    model = keras.Model(inputs=inputs, outputs=out, name="uacrf_keras3_resilience_forecaster")
    model.compile(
        optimizer=keras.optimizers.Adam(learning_rate=learning_rate),
        loss="binary_crossentropy",
        metrics=["accuracy"],
    )
    return keras, model


def _run_ray_tune_hpo(
    *,
    x_train: np.ndarray,
    y_train: np.ndarray,
    x_val: np.ndarray,
    y_val: np.ndarray,
    subgroup_val: np.ndarray,
    baseline_drift: float,
    keras_backend: str,
    tune_epochs: int = 5,
    tune_samples: int = 2,
) -> tuple[float, int, int]:
    """Run Ray Tune hyperparameter search over Keras 3 learning rate and hidden width."""
    from ray import tune

    def tune_trial(config: dict[str, Any]) -> None:
        _, model = _build_keras_forecaster(
            input_dim=x_train.shape[1],
            backend=keras_backend,
            hidden_units=int(config["hidden_units"]),
            learning_rate=float(config["learning_rate"]),
        )
        model.fit(x_train, y_train, epochs=tune_epochs, batch_size=32, verbose=0)
        preds = model.predict(x_val, verbose=0).ravel()
        metrics = compute_empirical_metrics(y_val, preds, subgroup_val, baseline_drift)
        tune.report({"calibration_brier": metrics["calibration_brier"]})

    tuner = tune.Tuner(
        tune.with_resources(tune_trial, {"cpu": 1}),
        param_space={
            "learning_rate": tune.choice([0.015, 0.02, 0.025]),
            "hidden_units": tune.choice([24, 32]),
        },
        tune_config=tune.TuneConfig(
            metric="calibration_brier",
            mode="min",
            num_samples=max(1, tune_samples),
        ),
    )
    results = tuner.fit()
    best = results.get_best_result(metric="calibration_brier", mode="min")
    best_cfg = best.config if best and best.config else {}
    return (
        float(best_cfg.get("learning_rate", 0.02)),
        int(best_cfg.get("hidden_units", 32)),
        len(results),
    )


def _build_ray_data_splits(ray, raw_windows: dict[str, np.ndarray], seed: int):
    """
    Create and preprocess a Ray Data Dataset across all telemetry features,
    normalize values in distributed batches via map_batches, and split train/val.
    """
    x_all = np.concatenate([raw_windows["x_train"], raw_windows["x_val"]], axis=0)
    y_all = np.concatenate([raw_windows["y_train"], raw_windows["y_val"]], axis=0)

    items = [
        {"features": x_all[i].tolist(), "label": float(y_all[i])}
        for i in range(len(y_all))
    ]
    raw_ds = ray.data.from_items(items)

    def normalize_batch(batch: dict[str, np.ndarray]) -> dict[str, np.ndarray]:
        stacked = np.stack([np.asarray(row, dtype=np.float32) for row in batch["features"]], axis=0)
        feats = np.clip(stacked, 0.0, 1.0)
        labels = np.asarray(batch["label"], dtype=np.float32)
        return {"features": feats, "label": labels}

    processed_ds = raw_ds.map_batches(normalize_batch, batch_format="numpy")
    train_ds, val_ds = processed_ds.train_test_split(test_size=0.25, shuffle=True, seed=seed)
    return train_ds, val_ds


def run_distributed_keras_ray_training(
    *,
    model_name: str,
    model_version: str,
    dataset_ref: str,
    tenant_id: str | None = None,
    environment_id: str | None = None,
    keras_backend: str = "torch",
    num_workers: int = 2,
    epochs: int = 12,
    ray_address: str | None = None,
    artifact_dir: str = "/tmp/uacrf-ml-artifacts",
    tune_samples: int = 2,
    deploy_to_serve: bool = True,
    require_live_dataset: bool = False,
    dataset_base_uri: str | None = None,
    telemetry_db_url: str | None = None,
    telemetry_sql_table: str = "telemetry_feature_window",
    seed: int = 42,
) -> TrainingResult:
    """
    Execute end-to-end distributed ML workflow using:
      1. Live Parquet / SQL / verified S03-S04 telemetry loader + Ray Data sharding
      2. Ray Tune (`tune.Tuner` hyperparameter optimization for Keras 3 width/learning rate)
      3. Ray Train (`TorchTrainer` + `get_dataset_shard` / distributed workers)
      4. Keras 3 (`keras>=3.15.1` multi-backend neural forecaster)
      5. Ray Serve (`ResilienceShadowPredictorDeployment` serving live SHADOW predictions)
    """
    os.makedirs(artifact_dir, exist_ok=True)
    os.environ.setdefault("RAY_AUTH_MODE", "disabled")

    import ray
    from ray import train as ray_train
    from ray.train import ScalingConfig
    from ray.train.torch import TorchTrainer

    pkg_parent = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

    raw_windows = load_telemetry_windows(
        dataset_ref=dataset_ref,
        tenant_id=tenant_id,
        environment_id=environment_id,
        require_live_dataset=require_live_dataset,
        dataset_base_uri=dataset_base_uri,
        telemetry_db_url=telemetry_db_url,
        telemetry_sql_table=telemetry_sql_table,
        seed=seed,
    )
    data_source_kind = str(raw_windows["data_source_kind"])
    effective_dataset_ref = f"{dataset_ref}#{dataset_sha256(raw_windows['x_train'], raw_windows['y_train'])}"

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

    # 1. Ray Data preprocessing & split
    train_ds, val_ds = _build_ray_data_splits(ray, raw_windows, seed=seed)
    train_rows = int(train_ds.count())
    val_rows = int(val_ds.count())

    val_batches = [b for b in val_ds.iter_batches(batch_size=val_rows, batch_format="numpy")]
    x_val = np.concatenate([b["features"] for b in val_batches], axis=0)
    y_val = np.concatenate([b["label"] for b in val_batches], axis=0)
    subgroup_val = raw_windows["subgroup_val"][: len(y_val)]
    baseline_drift = float(raw_windows["baseline_drift"][0])

    train_batches_all = [b for b in train_ds.iter_batches(batch_size=train_rows, batch_format="numpy")]
    x_train_all = np.concatenate([b["features"] for b in train_batches_all], axis=0)
    y_train_all = np.concatenate([b["label"] for b in train_batches_all], axis=0)

    # 2. Ray Tune Hyperparameter Optimization
    best_lr, best_hidden, trials_run = _run_ray_tune_hpo(
        x_train=x_train_all,
        y_train=y_train_all,
        x_val=x_val,
        y_val=y_val,
        subgroup_val=subgroup_val,
        baseline_drift=baseline_drift,
        keras_backend=keras_backend,
        tune_samples=tune_samples,
    )

    # 3. Ray Train + Ray Data Sharding + Keras 3
    if keras_backend == "torch":

        def train_loop_per_worker(config: dict[str, Any]) -> dict[str, Any]:
            import tempfile
            import torch
            from ray.train import Checkpoint

            os.environ["KERAS_BACKEND"] = "torch"
            keras_mod, model = _build_keras_forecaster(
                input_dim=len(FEATURE_COLUMNS),
                backend="torch",
                hidden_units=int(config["hidden_units"]),
                learning_rate=float(config["learning_rate"]),
            )
            torch.manual_seed(config["seed"])

            ctx = ray_train.get_context()
            rank = ctx.get_world_rank()

            # Stream this worker's Ray Data shard cleanly
            shard = ray_train.get_dataset_shard("train")
            shard_x, shard_y = [], []
            for batch in shard.iter_batches(batch_size=128, batch_format="numpy"):
                shard_x.append(batch["features"])
                shard_y.append(batch["label"])
            x_local = np.concatenate(shard_x, axis=0)
            y_local = np.concatenate(shard_y, axis=0)

            history = model.fit(
                x_local,
                y_local,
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
                "learning_rate": best_lr,
                "hidden_units": best_hidden,
                "artifact_dir": artifact_dir,
                "model_name": model_name,
                "model_version": model_version,
            },
            datasets={"train": train_ds},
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
        train_batches = [b for b in train_ds.iter_batches(batch_size=train_rows, batch_format="numpy")]
        x_train = np.concatenate([b["features"] for b in train_batches], axis=0)
        y_train = np.concatenate([b["label"] for b in train_batches], axis=0)

        @ray.remote
        def train_remote_keras_worker(backend: str, ep: int) -> dict[str, Any]:
            keras_mod, model = _build_keras_forecaster(
                input_dim=len(FEATURE_COLUMNS),
                backend=backend,
                hidden_units=best_hidden,
                learning_rate=best_lr,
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

    # 3. Optional Ray Serve Deployment (SHADOW_NON_AUTHORITATIVE)
    serve_route = None
    serve_status = "NOT_DEPLOYED"
    if deploy_to_serve:
        serve_route, _ = deploy_shadow_model(
            model_name=model_name,
            model_version=model_version,
            keras_backend=keras_backend,
            checkpoint_uri=ckpt_uri,
        )
        serve_status = "SERVING_SHADOW"

    return TrainingResult(
        model_name=model_name,
        model_version=model_version,
        framework=f"Keras {keras_ver} ({keras_backend}) + Ray {ray.__version__} [Data/Tune/Train/Serve]",
        training_dataset_ref=effective_dataset_ref,
        data_source_kind=data_source_kind,
        calibration_brier=brier,
        fairness_gap=fairness,
        drift_score=drift,
        ray_version=str(ray.__version__),
        keras_version=keras_ver,
        ray_workers=num_workers,
        ray_data_train_rows=train_rows,
        ray_data_val_rows=val_rows,
        tune_trials=trials_run,
        tuned_learning_rate=best_lr,
        tuned_hidden_units=best_hidden,
        ray_serve_route=serve_route,
        ray_serve_status=serve_status,
        loss_final=loss_final,
        checkpoint_uri=ckpt_uri,
    )
