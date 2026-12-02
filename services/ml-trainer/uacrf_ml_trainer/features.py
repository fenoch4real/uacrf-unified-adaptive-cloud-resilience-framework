from __future__ import annotations

import hashlib
import numpy as np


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
