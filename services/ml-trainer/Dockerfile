FROM python:3.12-slim

WORKDIR /app

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    UACRF_ML_TRAINING_ENABLED=false \
    KERAS_BACKEND=torch \
    PORT=8094

COPY pyproject.toml requirements.txt ./
RUN pip install --no-cache-dir -r requirements.txt

COPY uacrf_ml_trainer ./uacrf_ml_trainer
COPY tests ./tests
RUN pip install --no-cache-dir --no-build-isolation --no-deps -e .

EXPOSE 8094

HEALTHCHECK --interval=15s --timeout=5s --retries=5 \
  CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8094/health').read()"

CMD ["uvicorn", "uacrf_ml_trainer.app:app", "--host", "0.0.0.0", "--port", "8094"]
