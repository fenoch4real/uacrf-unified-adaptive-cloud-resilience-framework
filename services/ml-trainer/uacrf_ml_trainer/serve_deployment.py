from __future__ import annotations

import os

os.environ.setdefault("RAY_AUTH_MODE", "disabled")

from typing import Any

import numpy as np
from ray import serve

from .features import FEATURE_COLUMNS


@serve.deployment(num_replicas=1, ray_actor_options={"num_cpus": 0.5})
class ResilienceShadowPredictorDeployment:
    """
    Ray Serve deployment hosting a trained Keras 3 anomaly/outage forecaster.

    Runs strictly in SHADOW_NON_AUTHORITATIVE mode (ADR-002): predictions advise
    operators without holding write authority over S05 CoreRuleEvaluator or S11.
    """

    def __init__(
        self,
        model_name: str,
        model_version: str,
        keras_backend: str,
        checkpoint_uri: str,
    ) -> None:
        os.environ["KERAS_BACKEND"] = keras_backend
        os.environ.setdefault("RAY_AUTH_MODE", "disabled")
        import keras

        self.model_name = model_name
        self.model_version = model_version
        self.keras_backend = keras_backend
        self.keras_version = str(keras.__version__)
        self.checkpoint_uri = checkpoint_uri
        self.model = keras.saving.load_model(checkpoint_uri)

    def predict_shadow(self, features: dict[str, float]) -> dict[str, Any]:
        vector = np.array(
            [[float(features.get(col, 0.0)) for col in FEATURE_COLUMNS]],
            dtype=np.float32,
        )
        prob = float(self.model.predict(vector, verbose=0).ravel()[0])
        if prob >= 0.80:
            hint = "CRITICAL"
        elif prob >= 0.55:
            hint = "ELEVATED"
        elif prob >= 0.30:
            hint = "GUARDED"
        else:
            hint = "NORMAL"

        return {
            "model_name": self.model_name,
            "model_version": self.model_version,
            "keras_backend": self.keras_backend,
            "keras_version": self.keras_version,
            "incident_probability": round(prob, 4),
            "shadow_risk_hint": hint,
            "mode": "SHADOW_NON_AUTHORITATIVE",
            "authoritative_fallback": "S05 CoreRuleEvaluator",
            "checkpoint_uri": self.checkpoint_uri,
        }


_ACTIVE_HANDLES: dict[str, Any] = {}


def deploy_shadow_model(
    *,
    model_name: str,
    model_version: str,
    keras_backend: str,
    checkpoint_uri: str,
) -> tuple[str, Any]:
    """Bind and deploy the trained Keras 3 model onto local Ray Serve."""
    os.environ.setdefault("RAY_AUTH_MODE", "disabled")
    safe_route_slug = model_name.strip().lower().replace(" ", "-")
    route_prefix = f"/serve/{safe_route_slug}"
    app_name = f"uacrf-{safe_route_slug}"

    application = ResilienceShadowPredictorDeployment.bind(
        model_name=model_name,
        model_version=model_version,
        keras_backend=keras_backend,
        checkpoint_uri=checkpoint_uri,
    )
    handle = serve.run(application, name=app_name, route_prefix=route_prefix)
    _ACTIVE_HANDLES[app_name] = handle
    return route_prefix, handle


def predict_via_ray_serve(model_name: str, features: dict[str, float]) -> dict[str, Any]:
    """Invoke the live Ray Serve DeploymentHandle for non-authoritative shadow scoring."""
    safe_route_slug = model_name.strip().lower().replace(" ", "-")
    app_name = f"uacrf-{safe_route_slug}"
    handle = _ACTIVE_HANDLES.get(app_name)
    if handle is None:
        handle = serve.get_app_handle(app_name)
    return handle.predict_shadow.remote(features).result(timeout_s=30.0)
