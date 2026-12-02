from __future__ import annotations

import os
from dataclasses import dataclass

ALLOWED_BACKENDS = ("torch", "jax", "tensorflow")


@dataclass(frozen=True)
class TrainerSettings:
    """Fail-closed configuration for the optional UACRF Keras 3 + Ray trainer."""

    enabled: bool
    keras_backend: str
    ray_address: str | None
    default_num_workers: int
    max_workers: int
    artifact_dir: str
    require_live_dataset: bool
    dataset_base_uri: str | None
    telemetry_db_url: str | None
    telemetry_sql_table: str

    @classmethod
    def from_env(cls) -> "TrainerSettings":
        enabled = os.getenv("UACRF_ML_TRAINING_ENABLED", "false").strip().lower() in {
            "1",
            "true",
            "yes",
            "on",
        }
        backend = os.getenv("KERAS_BACKEND", "torch").strip().lower()
        if backend not in ALLOWED_BACKENDS:
            raise ValueError(f"Unsupported KERAS_BACKEND '{backend}'. Must be one of {ALLOWED_BACKENDS}.")
        ray_addr = os.getenv("UACRF_RAY_ADDRESS", "").strip() or None
        default_workers = max(1, int(os.getenv("UACRF_RAY_WORKERS", "2")))
        max_workers = max(default_workers, int(os.getenv("UACRF_RAY_MAX_WORKERS", "8")))
        artifact_dir = os.getenv("UACRF_ML_ARTIFACT_DIR", "/tmp/uacrf-ml-artifacts").strip()
        require_live_dataset = os.getenv("UACRF_ML_REQUIRE_LIVE_DATASET", "false").strip().lower() in {
            "1",
            "true",
            "yes",
            "on",
        }
        dataset_base_uri = os.getenv("UACRF_ML_DATASET_BASE_URI", "").strip() or None
        telemetry_db_url = os.getenv("UACRF_TELEMETRY_DB_URL", "").strip() or None
        telemetry_sql_table = os.getenv("UACRF_TELEMETRY_SQL_TABLE", "telemetry_feature_window").strip()
        return cls(
            enabled=enabled,
            keras_backend=backend,
            ray_address=ray_addr,
            default_num_workers=default_workers,
            max_workers=max_workers,
            artifact_dir=artifact_dir,
            require_live_dataset=require_live_dataset,
            dataset_base_uri=dataset_base_uri,
            telemetry_db_url=telemetry_db_url,
            telemetry_sql_table=telemetry_sql_table,
        )


def validate_dataset_ref(dataset_ref: str) -> None:
    """Reject empty or synthetic-fallback dataset references (ADR-002 / Patent 4)."""
    normalized = (dataset_ref or "").strip().lower()
    if not normalized:
        raise ValueError("training_dataset_ref must not be empty.")
    forbidden_markers = ("synthetic_fallback", "llm_summary", "runbook", "knowledge_doc")
    for marker in forbidden_markers:
        if marker in normalized:
            raise ValueError(
                f"SYNTHETIC_FALLBACK_FORBIDDEN: dataset reference cannot contain '{marker}'."
            )
