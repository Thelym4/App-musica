"""Espectro sincronizado con el tiempo de la pista, por tiempo limitado y bajo demanda."""
import base64
import functools
import subprocess
import threading

import numpy as np
from fastapi import APIRouter, Depends, HTTPException, Query

from .. import db
from ..auth import require_auth
from ..config import MUSIC_DIR

router = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])
RATE, FPS, WIDTH, BANDS, SECONDS = 20000, 25, 2048, 48, 60
HOP = RATE // FPS
_window = np.hanning(WIDTH).astype(np.float32)
_bins = np.maximum.accumulate(np.rint(np.geomspace(3, 960, BANDS + 1)).astype(int))
_slots = threading.BoundedSemaphore(2)


def frames(raw: bytes) -> bytes:
    """48 bandas logarítmicas y un pulso de graves por cada 40 ms de audio."""
    samples = np.frombuffer(raw, dtype="<f4")
    if not len(samples):
        return b""
    padded = np.pad(samples, (WIDTH // 2, WIDTH // 2 - 1))
    view = np.lib.stride_tricks.sliding_window_view(padded, WIDTH)[::HOP]
    levels = np.empty((len(view), BANDS), dtype=np.float32)
    for start in range(0, len(view), 96):
        part = view[start:start + 96]
        mag = np.abs(np.fft.rfft(part * _window, axis=1)) * (4 / WIDTH)
        for i, (a, b) in enumerate(zip(_bins, _bins[1:])):
            levels[start:start+len(part), i] = mag[:, a:max(a+1, b)].max(axis=1)
    bass = levels[:, :15].max(axis=1)
    floor = np.convolve(np.pad(bass, (12, 0)), np.ones(12) / 12, mode="valid")[:-1]
    strength = np.clip((bass - floor * 1.13) / (.04 + floor), 0, 1)
    pulse = 0.0
    packed = np.empty((len(view), BANDS + 1), dtype=np.uint8)
    dbfs = 20 * np.log10(np.maximum(levels, 1e-6)) + np.linspace(0, 12, BANDS)
    packed[:, :BANDS] = np.clip((dbfs + 65) * 255 / 62, 0, 255)
    for i, onset in enumerate(strength):
        pulse = max(pulse * .79, onset)
        packed[i, BANDS] = round(255 * pulse)
    return packed.tobytes()


@functools.lru_cache(maxsize=80)
def analyse(path, modified, size, part):
    with _slots:
        proc = subprocess.run([
            "ffmpeg", "-nostdin", "-v", "error", "-threads", "1",
            "-protocol_whitelist", "file,pipe", "-ss", str(part * SECONDS), "-i", str(path),
            "-t", str(SECONDS), "-vn", "-map", "0:a:0", "-ac", "1",
            "-ar", str(RATE), "-f", "f32le", "pipe:1"
        ], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, check=True, timeout=18)
    return base64.b64encode(frames(proc.stdout)).decode("ascii")


@router.get("/tracks/{track_id}/spectrum")
def spectrum(track_id: int, part: int = Query(0, ge=0, le=10080)):
    row = db.query_one("SELECT path FROM tracks WHERE id=?", (track_id,))
    if not row:
        raise HTTPException(404, "Canción no encontrada")
    path = (MUSIC_DIR / row["path"]).resolve()
    if MUSIC_DIR not in path.parents or not path.is_file():
        raise HTTPException(404, "Archivo no encontrado")
    try:
        info = path.stat()
        data = analyse(path, info.st_mtime_ns, info.st_size, part)
    except (OSError, subprocess.SubprocessError) as exc:
        raise HTTPException(422, "No se ha podido analizar la pista.") from exc
    return {"part": part, "fps": FPS, "stride": BANDS + 1, "seconds": SECONDS, "frames": data}
