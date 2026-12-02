from __future__ import annotations

import hashlib
import os
import re
import sqlite3
from typing import Any
from urllib.parse import urlparse

import numpy as np
import pandas as pd


FEATURE_COLUMNS = (
    "infra_cpu_sat",
    "infra_net_loss",
    "platform_dlq_norm",
    "app_error_burn",
    "data_pool_sat",
    "ai_subgroup_drift",
    "graph_blast_radius_norm",
    "upstream_anomaly_rate",
)

_SAFE_SQL_IDENTIFIER = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*(\.[A-Za-z_][A-Za-z0-9_]*)?$")
_MIN_TRAINING_ROWS = 16


def prepare_telemetry_windows(
    seed: int = 42, num_samples: int = 512, horizon_shift: float = 0.0
) -> dict[str, np.ndarray]:
    """
    Build normalized multi-layer telemetry feature windows and holdout splits.

    In live clusters, upstream S03/S04 verified telemetry exports replace this
    deterministic local telemetry matrix using the exact 8-column schema above.
    """
    rng = np.random.default_rng(seed)
    x = rng.uniform(0.0, 1.0, size=(num_samples, len(FEATURE_COLUMNS))).astype(np.float32)

    # Subgroup indicator (0 = standard region/tier, 1 = protected regulated/high-value tier)
    subgroup = (rng.random(num_samples) > 0.65).astype(np.int32)

    # Underlying risk score combining coupled Infra, Platform, App, Data, AI & Graph stress
    stress = (
        0.14 * x[:, 0]
        + 0.16 * x[:, 1]
        + 0.10 * x[:, 2]
        + 0.22 * x[:, 3]
        + 0.14 * x[:, 4]
        + 0.08 * x[:, 5]
        + 0.08 * x[:, 6]
        + 0.08 * x[:, 7]
    )
    logit = 12.0 * (stress - 0.52) + horizon_shift
    probs = 1.0 / (1.0 + np.exp(-logit))
    y = (probs >= 0.50).astype(np.float32)

    split = int(num_samples * 0.75)
    drift_shift = min(
        0.95,
        float(np.mean(np.abs(np.mean(x[split:], axis=0) - np.mean(x[:split], axis=0)))) * 2.0,
    )

    return {
        "x_train": x[:split],
        "y_train": y[:split],
        "x_val": x[split:],
        "y_val": y[split:],
        "subgroup_val": subgroup[split:],
        "baseline_drift": np.array([drift_shift], dtype=np.float32),
    }


def compute_empirical_metrics(
    y_true: np.ndarray, y_prob: np.ndarray, subgroup: np.ndarray, baseline_drift: float
) -> dict[str, float]:
    """
    Compute the exact 3 empirical Model Card metrics enforced by S08 MlPromotionService:
      - calibration_brier (must stay <= 0.12 to promote to BOUNDED_AUTOMATION)
      - fairness_gap      (must stay <= 0.05 across customer/workload subgroups)
      - drift_score       (must stay <= 0.15)
    """
    y_true_f = y_true.astype(np.float64).ravel()
    y_prob_f = np.clip(y_prob.astype(np.float64).ravel(), 1e-6, 1.0 - 1e-6)

    brier = float(np.mean((y_prob_f - y_true_f) ** 2))

    # Fairness gap: absolute difference in Brier/calibration error across subgroups
    mask0 = subgroup == 0
    mask1 = subgroup == 1
    if np.any(mask0) and np.any(mask1):
        err0 = float(np.mean(np.abs(y_prob_f[mask0] - y_true_f[mask0])))
        err1 = float(np.mean(np.abs(y_prob_f[mask1] - y_true_f[mask1])))
        fairness_gap = abs(err0 - err1)
    else:
        fairness_gap = 0.0

    # Include calibration sharpness vs observed mean rate in drift assessment
    rate_shift = abs(float(np.mean(y_prob_f) - np.mean(y_true_f)))
    drift_score = float(min(1.0, max(baseline_drift, rate_shift)))

    return {
        "calibration_brier": round(brier, 4),
        "fairness_gap": round(fairness_gap, 4),
        "drift_score": round(drift_score, 4),
    }


def dataset_sha256(x: np.ndarray, y: np.ndarray) -> str:
    h = hashlib.sha256()
    h.update(x.tobytes())
    h.update(y.tobytes())
    return "sha256:" + h.hexdigest()[:32]


def load_telemetry_windows(
    *,
    dataset_ref: str,
    tenant_id: str | None = None,
    environment_id: str | None = None,
    require_live_dataset: bool = False,
    dataset_base_uri: str | None = None,
    telemetry_db_url: str | None = None,
    telemetry_sql_table: str = "telemetry_feature_window",
    seed: int = 42,
) -> dict[str, Any]:
    """
    Load canonical 8-feature resilience windows from Parquet, SQL (PostgreSQL/SQLite),
    or deterministic dev windows when live datasets are not required.
    """
    ref = (dataset_ref or "").strip()
    lower = ref.lower()

    if lower.startswith("parquet://"):
        return _load_parquet_windows(ref[len("parquet://"):])

    if lower.startswith(("file://", "s3://", "gs://")) or lower.endswith(".parquet") or os.path.exists(ref):
        return _load_parquet_windows(ref)

    if lower.startswith(("sqlite://", "postgres://", "postgresql://")):
        return _load_sql_windows(ref, telemetry_sql_table, tenant_id, environment_id)

    if lower.startswith("sql://"):
        if not telemetry_db_url:
            raise ValueError("TELEMETRY_DB_UNCONFIGURED: UACRF_TELEMETRY_DB_URL is required for sql:// dataset references.")
        table_override = ref[len("sql://"):].strip("/") or telemetry_sql_table
        return _load_sql_windows(telemetry_db_url, table_override, tenant_id, environment_id)

    if lower.startswith("dataset://") and dataset_base_uri:
        slug = ref[len("dataset://"):].strip("/").split("#", 1)[0]
        resolved = f"{dataset_base_uri.rstrip('/')}/{slug}.parquet"
        return _load_parquet_windows(resolved)

    if require_live_dataset:
        raise ValueError(
            "LIVE_DATASET_REQUIRED: UACRF_ML_REQUIRE_LIVE_DATASET=true prohibits seeded fallback for "
            f"'{dataset_ref}'. Provide a Parquet URI, SQL DSN, or UACRF_ML_DATASET_BASE_URI."
        )

    windows = prepare_telemetry_windows(seed=seed, num_samples=512)
    return {**windows, "data_source_kind": "SEEDED_DEV"}


def _load_parquet_windows(uri_or_path: str) -> dict[str, Any]:
    path = uri_or_path
    if uri_or_path.lower().startswith("file://"):
        parsed = urlparse(uri_or_path)
        path = parsed.path

    if uri_or_path.lower().startswith(("s3://", "gs://")):
        import ray

        df = ray.data.read_parquet(uri_or_path).to_pandas()
    else:
        import pyarrow.parquet as pq

        if not os.path.exists(path):
            raise ValueError(f"PARQUET_NOT_FOUND: Telemetry dataset path '{path}' does not exist.")
        df = pq.read_table(path).to_pandas()

    return _finalize_dataframe_windows(df, source_kind="PARQUET")


def _load_sql_windows(
    dsn: str,
    table_name: str,
    tenant_id: str | None,
    environment_id: str | None,
) -> dict[str, Any]:
    if not _SAFE_SQL_IDENTIFIER.match(table_name):
        raise ValueError(f"INVALID_SQL_TABLE: Unsupported telemetry table identifier '{table_name}'.")

    select_cols = ", ".join(FEATURE_COLUMNS)
    label_expr = "incident_label"
    filters: list[str] = []
    params: list[Any] = []

    if dsn.lower().startswith("sqlite://"):
        db_path = urlparse(dsn).path or dsn[len("sqlite://"):]
        if not db_path:
            raise ValueError("INVALID_SQLITE_URI: SQLite path is required.")
        with sqlite3.connect(db_path) as conn:
            col_names = {
                row[1].lower()
                for row in conn.execute(f"PRAGMA table_info({table_name})").fetchall()
            }
            if not col_names:
                raise ValueError(f"TELEMETRY_TABLE_MISSING: SQL table '{table_name}' does not exist.")
            resolved_label = "incident_label" if "incident_label" in col_names else "label"
            subgroup_col = ", subgroup" if "subgroup" in col_names else ", 0 AS subgroup"
            if tenant_id and "tenant_id" in col_names:
                filters.append("tenant_id = ?")
                params.append(tenant_id)
            if environment_id and "environment_id" in col_names:
                filters.append("environment_id = ?")
                params.append(environment_id)
            if "qualification_status" in col_names:
                filters.append("UPPER(qualification_status) IN ('QUALIFIED', 'VERIFIED')")
            where_sql = f" WHERE {' AND '.join(filters)}" if filters else ""
            query = f"SELECT {select_cols}, {resolved_label} AS incident_label{subgroup_col} FROM {table_name}{where_sql}"
            df = pd.read_sql_query(query, conn, params=params)
        return _finalize_dataframe_windows(df, source_kind="SQL_SQLITE")

    try:
        import psycopg
    except ImportError as exc:
        raise RuntimeError(
            "POSTGRES_DRIVER_MISSING: Install psycopg[binary]>=3.2.0 to query PostgreSQL telemetry exports."
        ) from exc

    with psycopg.connect(dsn) as conn:
        if tenant_id:
            filters.append("tenant_id::text = %s")
            params.append(tenant_id)
        if environment_id:
            filters.append("environment_id::text = %s")
            params.append(environment_id)
        filters.append("UPPER(qualification_status) IN ('QUALIFIED', 'VERIFIED')")
        where_sql = f" WHERE {' AND '.join(filters)}"
        query = f"SELECT {select_cols}, {label_expr} AS incident_label, subgroup FROM {table_name}{where_sql}"
        with conn.cursor() as cur:
            cur.execute(query, params)
            rows = cur.fetchall()
            cols = [desc.name for desc in cur.description]
        df = pd.DataFrame(rows, columns=cols)

    return _finalize_dataframe_windows(df, source_kind="SQL_POSTGRES")


def _finalize_dataframe_windows(df: pd.DataFrame, *, source_kind: str) -> dict[str, Any]:
    if "qualification_status" in df.columns:
        df = df[df["qualification_status"].astype(str).str.upper().isin(["QUALIFIED", "VERIFIED"])]

    missing_features = [col for col in FEATURE_COLUMNS if col not in df.columns]
    if missing_features:
        raise ValueError(f"MISSING_FEATURE_COLUMNS: Telemetry dataset missing {missing_features}.")

    label_col = "incident_label" if "incident_label" in df.columns else ("label" if "label" in df.columns else None)
    if label_col is None:
        raise ValueError("MISSING_LABEL_COLUMN: Telemetry dataset must contain 'incident_label' or 'label'.")

    if len(df) < _MIN_TRAINING_ROWS:
        raise ValueError(
            f"LIVE_DATASET_INSUFFICIENT_ROWS: Expected at least {_MIN_TRAINING_ROWS} verified rows, got {len(df)}."
        )

    x = df[list(FEATURE_COLUMNS)].to_numpy(dtype=np.float32)
    y = df[label_col].to_numpy(dtype=np.float32)
    if not (np.all(np.isfinite(x)) and np.all(np.isfinite(y))):
        raise ValueError("LIVE_DATASET_NON_FINITE_VALUES: Dataset contains NaN or Inf values.")

    x = np.clip(x, 0.0, 1.0)
    y = np.clip(y, 0.0, 1.0)
    subgroup = (
        df["subgroup"].to_numpy(dtype=np.int32)
        if "subgroup" in df.columns
        else np.zeros(len(df), dtype=np.int32)
    )

    split = max(1, min(len(df) - 1, int(len(df) * 0.75)))
    drift_shift = min(
        0.95,
        float(np.mean(np.abs(np.mean(x[split:], axis=0) - np.mean(x[:split], axis=0)))) * 2.0,
    )

    return {
        "x_train": x[:split],
        "y_train": y[:split],
        "x_val": x[split:],
        "y_val": y[split:],
        "subgroup_val": subgroup[split:],
        "baseline_drift": np.array([drift_shift], dtype=np.float32),
        "data_source_kind": source_kind,
    }
