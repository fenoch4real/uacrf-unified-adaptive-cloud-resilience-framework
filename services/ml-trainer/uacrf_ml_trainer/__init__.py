"""UACRF Optional Keras 3 + Ray Distributed ML Trainer package."""

import os

# Must execute before any `import ray` so client and GCS head processes agree in Ray >=2.61.0.
os.environ.setdefault("RAY_AUTH_MODE", "disabled")
