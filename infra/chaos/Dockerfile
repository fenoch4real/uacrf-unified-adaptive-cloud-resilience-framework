FROM python:3.12-slim

WORKDIR /chaos
COPY requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt
COPY . .

EXPOSE 8490
CMD ["uvicorn", "uacrf_chaos.target_server:app", "--host", "0.0.0.0", "--port", "8490"]
