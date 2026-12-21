FROM python:3.11-slim

LABEL org.opencontainers.image.title="schlong-bridge" \
      org.opencontainers.image.source="https://github.com/ypurpl/schlong" \
      org.opencontainers.image.description="Self-hosted FastAPI bridge wrapping pyschlage for remote Schlage Wi-Fi smart lock control" \
      org.opencontainers.image.licenses="MIT"

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1 \
    PORT=8000

RUN groupadd --system bridge && useradd --system --gid bridge --create-home bridge

WORKDIR /app

COPY requirements.txt .
RUN pip install --upgrade pip && pip install -r requirements.txt

COPY --chown=bridge:bridge main.py .

USER bridge

EXPOSE 8000

HEALTHCHECK --interval=60s --timeout=5s --start-period=15s --retries=3 \
  CMD python -c "import socket; s=socket.create_connection(('127.0.0.1', 8000), 3); s.close()"

CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000", "--proxy-headers", "--no-access-log"]
