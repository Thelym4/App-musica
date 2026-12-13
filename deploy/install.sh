#!/usr/bin/env bash
# Instalador de Onda para Ubuntu Server (contenedor LXC de Proxmox o máquina virtual).
# Uso (como root, desde la carpeta del repositorio):   sudo bash deploy/install.sh
# Volver a ejecutarlo actualiza la instalación sin tocar tu música ni tu configuración.
set -euo pipefail

APP_DIR=/opt/onda
DATA_DIR=${ONDA_DATA_DIR:-/var/lib/onda}
MUSIC_DIR=${ONDA_MUSIC_DIR:-/srv/music}
PORT=${ONDA_PORT:-8800}
ENV_FILE=/etc/onda.env
NODE_VERSION=22.12.0
SRC_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

[ "$(id -u)" -eq 0 ] || { echo "Ejecuta este script como root (sudo)."; exit 1; }
say() { printf '\n\033[1;35m==> %s\033[0m\n' "$*"; }

say "Instalando dependencias del sistema"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq python3 python3-venv python3-pip ffmpeg curl unzip xz-utils ca-certificates rsync >/dev/null

say "Instalando Deno (necesario para que yt-dlp pueda descargar de YouTube)"
if ! command -v deno >/dev/null 2>&1; then
  curl -fsSL https://deno.land/install.sh | DENO_INSTALL=/usr/local sh -s -- -y --no-modify-path >/dev/null
fi
deno --version | head -1

say "Creando usuario y carpetas"
id onda >/dev/null 2>&1 || useradd --system --home "$DATA_DIR" --shell /usr/sbin/nologin onda
mkdir -p "$APP_DIR" "$DATA_DIR" "$MUSIC_DIR"
rsync -a --delete --exclude node_modules --exclude .git --exclude 'client/dist' --exclude '.venv' "$SRC_DIR"/ "$APP_DIR"/

say "Preparando Node.js (solo para compilar la interfaz)"
NODE_BIN="$APP_DIR/.node/bin"
if [ ! -x "$NODE_BIN/node" ]; then
  arch=$(uname -m); case "$arch" in x86_64) narch=x64;; aarch64) narch=arm64;; *) echo "Arquitectura no soportada: $arch"; exit 1;; esac
  mkdir -p "$APP_DIR/.node"
  curl -fsSL "https://nodejs.org/dist/v$NODE_VERSION/node-v$NODE_VERSION-linux-$narch.tar.xz" | tar -xJ -C "$APP_DIR/.node" --strip-components=1
fi
export PATH="$NODE_BIN:$PATH"

say "Compilando la interfaz (cliente PWA)"
cd "$APP_DIR/client"
npm install --no-audit --no-fund --loglevel=error
npm run build >/dev/null
echo "Cliente compilado en $APP_DIR/client/dist"

say "Instalando el servidor (Python)"
python3 -m venv "$APP_DIR/.venv"
"$APP_DIR/.venv/bin/pip" install -q --upgrade pip
"$APP_DIR/.venv/bin/pip" install -q -r "$APP_DIR/server/requirements.txt"

if [ ! -f "$ENV_FILE" ]; then
  say "Creando configuración en $ENV_FILE"
  PASS=${ONDA_PASSWORD:-}
  if [ -z "$PASS" ] && [ -t 0 ]; then
    read -r -s -p "Elige una contraseña para Onda (vacío = generar una): " PASS; echo
  fi
  [ -n "$PASS" ] || PASS=$(tr -dc 'A-Za-z0-9' </dev/urandom | head -c 16)
  cat > "$ENV_FILE" <<CONF
# Configuración de Onda. Tras cambiarla: systemctl restart onda
ONDA_PASSWORD=$PASS
ONDA_PORT=$PORT
ONDA_HOST=0.0.0.0
ONDA_MUSIC_DIR=$MUSIC_DIR
ONDA_DATA_DIR=$DATA_DIR
ONDA_CLIENT_DIR=$APP_DIR/client/dist
# Formato de las descargas: opus (recomendado, mejor calidad/tamaño), mp3, m4a o flac
ONDA_AUDIO_FORMAT=opus
ONDA_CONCURRENT_DOWNLOADS=2
# Opcional: cookies de YouTube en formato Netscape si YouTube pide verificación
#ONDA_YTDLP_COOKIES=$DATA_DIR/cookies.txt
CONF
  chmod 600 "$ENV_FILE"
  NEW_PASS=$PASS
fi

chown -R onda:onda "$DATA_DIR"
chown onda:onda "$MUSIC_DIR"
chown -R onda:onda "$APP_DIR/.venv"

say "Configurando servicios systemd"
install -m 644 "$APP_DIR/deploy/onda.service" /etc/systemd/system/onda.service
install -m 644 "$APP_DIR/deploy/onda-ytdlp-update.service" /etc/systemd/system/onda-ytdlp-update.service
install -m 644 "$APP_DIR/deploy/onda-ytdlp-update.timer" /etc/systemd/system/onda-ytdlp-update.timer
systemctl daemon-reload
systemctl enable --now onda.service onda-ytdlp-update.timer >/dev/null
systemctl restart onda.service

sleep 2
IP=$(hostname -I | awk '{print $1}')
say "¡Listo!"
echo "  Abre:        http://$IP:$PORT"
[ -n "${NEW_PASS:-}" ] && echo "  Contraseña:  $NEW_PASS   (guardada en $ENV_FILE)"
echo "  Música en:   $MUSIC_DIR"
echo "  Registros:   journalctl -u onda -f"
echo
echo "  Para instalarla como app en Android/Windows necesitas HTTPS: mira la sección"
echo "  «Acceso desde fuera y HTTPS» del README (Tailscale lo hace en 2 comandos)."
