"""Playlists: crear, editar, ordenar y añadir/quitar canciones."""
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel

from .. import db
from ..auth import require_auth
from ..library import add_to_playlist
from .library import TRACK_COLS

router = APIRouter(prefix="/api/playlists", dependencies=[Depends(require_auth)])


class PlaylistIn(BaseModel):
    name: str | None = None
    description: str | None = None
    theme: str | None = None


class TrackIds(BaseModel):
    track_ids: list[int]


@router.get("")
def list_playlists():
    return db.query(
        """SELECT p.id, p.name, p.description, p.theme, p.updated_at, COUNT(pt.track_id) AS tracks,
                  COALESCE(SUM(t.duration),0) AS duration,
                  (SELECT t2.cover FROM playlist_tracks x JOIN tracks t2 ON t2.id=x.track_id
                   WHERE x.playlist_id=p.id AND t2.cover IS NOT NULL ORDER BY x.position LIMIT 1) AS cover
           FROM playlists p
           LEFT JOIN playlist_tracks pt ON pt.playlist_id=p.id
           LEFT JOIN tracks t ON t.id=pt.track_id
           GROUP BY p.id ORDER BY p.updated_at DESC"""
    )


@router.post("")
def create_playlist(body: PlaylistIn):
    if not body.name or not body.name.strip():
        raise HTTPException(400, "El nombre es obligatorio")
    pid = db.execute("INSERT INTO playlists (name, description, theme) VALUES (?,?,?)",
                     (body.name.strip(), body.description or "", body.theme))
    return get_playlist(pid)


@router.get("/{pid}")
def get_playlist(pid: int):
    p = db.query_one("SELECT * FROM playlists WHERE id=?", (pid,))
    if not p:
        raise HTTPException(404, "Playlist no encontrada")
    cols = ", ".join("t." + c.strip() for c in TRACK_COLS.split(",")[:-1])
    p["tracks"] = db.query(
        f"SELECT {cols}, pt.added_at AS added_to_playlist FROM playlist_tracks pt JOIN tracks t ON t.id=pt.track_id "
        "WHERE pt.playlist_id=? ORDER BY pt.position",
        (pid,),
    )
    covers = []
    for t in p["tracks"]:
        if t["cover"] and t["cover"] not in covers:
            covers.append(t["cover"])
        if len(covers) == 4:
            break
    p["covers"] = covers
    p["color"] = next((t["color"] for t in p["tracks"] if t["color"]), None)
    return p


@router.patch("/{pid}")
def update_playlist(pid: int, body: PlaylistIn):
    fields = body.model_dump(exclude_unset=True)
    if fields:
        cols = ", ".join(f"{k}=?" for k in fields)
        db.execute(f"UPDATE playlists SET {cols}, updated_at=datetime('now') WHERE id=?", (*fields.values(), pid))
    return get_playlist(pid)


@router.delete("/{pid}")
def delete_playlist(pid: int):
    db.execute("DELETE FROM playlists WHERE id=?", (pid,))
    return {"ok": True}


@router.post("/{pid}/tracks")
def add_tracks(pid: int, body: TrackIds):
    if not db.query_one("SELECT 1 FROM playlists WHERE id=?", (pid,)):
        raise HTTPException(404, "Playlist no encontrada")
    for tid in body.track_ids:
        add_to_playlist(pid, tid)
    return {"ok": True}


@router.delete("/{pid}/tracks/{track_id}")
def remove_track(pid: int, track_id: int):
    db.execute("DELETE FROM playlist_tracks WHERE playlist_id=? AND track_id=?", (pid, track_id))
    return {"ok": True}


@router.put("/{pid}/order")
def reorder(pid: int, body: TrackIds):
    with db.tx() as conn:
        for pos, tid in enumerate(body.track_ids):
            conn.execute("UPDATE playlist_tracks SET position=? WHERE playlist_id=? AND track_id=?", (pos, pid, tid))
    return {"ok": True}
