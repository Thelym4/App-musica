# --- Compilar la interfaz ---
FROM node:22-alpine AS client
WORKDIR /client
COPY client/package*.json ./
RUN npm install --no-audit --no-fund
COPY client/ ./
RUN npm run build

# --- Servidor ---
FROM python:3.12-slim
RUN apt-get update && apt-get install -y --no-install-recommends ffmpeg curl unzip ca-certificates \
    && curl -fsSL https://deno.land/install.sh | DENO_INSTALL=/usr/local sh -s -- -y --no-modify-path \
    && apt-get purge -y unzip && rm -rf /var/lib/apt/lists/*
WORKDIR /app/server
COPY server/requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY server/ .
COPY --from=client /client/dist /app/client/dist
ENV ONDA_MUSIC_DIR=/music ONDA_DATA_DIR=/data ONDA_CLIENT_DIR=/app/client/dist ONDA_PORT=8800
VOLUME ["/music", "/data"]
EXPOSE 8800
CMD ["python", "-m", "app.main"]
