"""Descargas: añadir enlaces/búsquedas, ver la cola y recibir el progreso en tiempo real (SSE)."""
import asyncio
import json
from urllib.parse import urlparse

from fastapi import APIRouter, Depends, HTTPException, Request
from fastapi.responses import StreamingResponse
from pydantic import BaseModel

from .. import db
from ..auth import require_auth
from ..downloader import manager

router = APIRouter(prefix="/api/downloads", dependencies=[Depends(require_auth)])


class DownloadIn(BaseModel):
    input: str
    selected: bool = False
    playlist_id: int | None = None
    new_playlist: str | None = None


def _jobs():
    return db.query(
        """SELECT d.id, d.kind, d.input, d.status, d.progress, d.title, d.message, d.track_id, d.playlist_id,
                  d.created_at, t.cover, p.name AS playlist_name
           FROM downloads d
           LEFT JOIN tracks t ON t.id=d.track_id
           LEFT JOIN playlists p ON p.id=d.playlist_id
           ORDER BY CASE d.status WHEN 'running' THEN 0 WHEN 'queued' THEN 1 WHEN 'error' THEN 2 ELSE 3 END,
                    CASE WHEN d.status IN ('done','skipped') THEN -d.id ELSE d.id END
           LIMIT 300"""
    )


@router.post("")
def add(body: DownloadIn):
    if not body.input.strip():
        raise HTTPException(400, "Pega al menos un enlace o el nombre de una canción")
    if body.selected:
        url = urlparse(body.input)
        if ("\r" in body.input or "\n" in body.input or url.scheme != "https" or
                url.netloc not in {"www.youtube.com", "music.youtube.com", "soundcloud.com",
                                   "www.soundcloud.com", "api.soundcloud.com", "www.dailymotion.com"}):
            raise HTTPException(400, "Elige un resultado de la búsqueda.")
    ids = manager.enqueue(body.input, body.playlist_id, body.new_playlist, selected=body.selected)
    return {"ids": ids}


@router.get("")
def list_jobs():
    return _jobs()


@router.get("/events")
async def events(request: Request):
    """Envía la cola completa cada vez que cambia algo (Server-Sent Events)."""

    async def gen():
        last = -1
        idle = 0
        while not await request.is_disconnected():
            if manager.version != last:
                last = manager.version
                data = await asyncio.to_thread(_jobs)
                yield f"data: {json.dumps(data, ensure_ascii=False)}\n\n"
                idle = 0
            else:
                idle += 1
                if idle % 30 == 0:
                    yield ": ping\n\n"
            await asyncio.sleep(0.5)

    return StreamingResponse(gen(), media_type="text/event-stream",
                             headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"})


@router.post("/{job_id}/retry")
def retry(job_id: int):
    manager.retry(job_id)
    return {"ok": True}


@router.delete("/finished")
def clear():
    manager.clear_finished()
    return {"ok": True}


@router.delete("/{job_id}")
def cancel(job_id: int):
    manager.cancel(job_id)
    return {"ok": True}
