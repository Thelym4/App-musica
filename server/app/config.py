"""Configuración del servidor (variables de entorno o fichero .env)."""
import os
import secrets
from pathlib import Path


def _load_dotenv() -> None:
    for candidate in (Path.cwd() / ".env", Path(__file__).resolve().parents[1] / ".env"):
        if candidate.is_file():
            for line in candidate.read_text(encoding="utf-8").splitlines():
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                key, value = line.split("=", 1)
                os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))
            break


_load_dotenv()

BASE_DIR = Path(__file__).resolve().parents[2]
MUSIC_DIR = Path(os.environ.get("ONDA_MUSIC_DIR", BASE_DIR / "music")).resolve()
DATA_DIR = Path(os.environ.get("ONDA_DATA_DIR", BASE_DIR / "data")).resolve()
CLIENT_DIR = Path(os.environ.get("ONDA_CLIENT_DIR", BASE_DIR / "client" / "dist")).resolve()

COVERS_DIR = DATA_DIR / "covers"
TMP_DIR = DATA_DIR / "tmp"
DB_PATH = DATA_DIR / "onda.db"

# Contraseña de acceso. Vacía = sin login (solo recomendable en red local de confianza).
APP_PASSWORD = os.environ.get("ONDA_PASSWORD", "")

# Formato en el que se guardan las canciones: opus (recomendado), mp3, m4a o flac.
AUDIO_FORMAT = os.environ.get("ONDA_AUDIO_FORMAT", "opus").lower()
if AUDIO_FORMAT not in {"opus", "mp3", "m4a", "flac"}:
    AUDIO_FORMAT = "opus"

CONCURRENT_DOWNLOADS = max(1, int(os.environ.get("ONDA_CONCURRENT_DOWNLOADS", "2")))

# Fichero de cookies opcional para yt-dlp (útil si YouTube pide verificación).
YTDLP_COOKIES = os.environ.get("ONDA_YTDLP_COOKIES", "")

for d in (MUSIC_DIR, DATA_DIR, COVERS_DIR, TMP_DIR):
    d.mkdir(parents=True, exist_ok=True)

_secret_file = DATA_DIR / ".secret"
if not _secret_file.exists():
    _secret_file.write_text(secrets.token_hex(32))
    try:
        _secret_file.chmod(0o600)
    except OSError:
        pass
SECRET_KEY = os.environ.get("ONDA_SECRET") or _secret_file.read_text().strip()

AUDIO_EXTENSIONS = {".opus", ".ogg", ".mp3", ".m4a", ".flac", ".wav", ".aac", ".webm"}
