"""Biblioteca: canciones, álbumes, artistas, búsqueda, streaming, letras y estadísticas."""
import mimetypes

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import FileResponse
from pydantic import BaseModel

from .. import db
from ..auth import require_auth
from ..config import MUSIC_DIR
from ..library import delete_track, scan_library
from ..metadata import cover_path

router = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])

TRACK_COLS = ("id, title, artist, album, album_artist, year, genre, track_no, duration, format, cover, color, "
              "liked, play_count, last_played, added_at, (lyrics_synced IS NOT NULL OR lyrics_plain IS NOT NULL) AS has_lyrics")

SORTS = {
    "added": "added_at DESC, id DESC",
    "title": "title COLLATE NOCASE",
    "artist": "artist COLLATE NOCASE, album COLLATE NOCASE, track_no",
    "album": "album COLLATE NOCASE, track_no",
    "plays": "play_count DESC, last_played DESC",
    "recent": "last_played DESC",
    "duration": "duration DESC",
}

mimetypes.add_type("audio/ogg", ".opus")
mimetypes.add_type("audio/mp4", ".m4a")
mimetypes.add_type("audio/flac", ".flac")


@router.get("/tracks")
def list_tracks(q: str = "", sort: str = "added", liked: bool = False, limit: int = 5000, offset: int = 0):
    where, params = [], []
    if q:
        for word in q.split():
            where.append("(title LIKE ? OR artist LIKE ? OR album LIKE ? OR genre LIKE ?)")
            params += [f"%{word}%"] * 4
    if liked:
        where.append("liked=1")
    sql = f"SELECT {TRACK_COLS} FROM tracks"
    if where:
        sql += " WHERE " + " AND ".join(where)
    sql += f" ORDER BY {SORTS.get(sort, SORTS['added'])} LIMIT ? OFFSET ?"
    return db.query(sql, (*params, limit, offset))


@router.get("/search")
def search(q: str):
    like = f"%{q}%"
    tracks = list_tracks(q=q, sort="plays", limit=50)
    lyric_hits = db.query(
        f"SELECT {TRACK_COLS} FROM tracks WHERE (lyrics_plain LIKE ? OR lyrics_synced LIKE ?) LIMIT 20", (like, like)
    )
    ids = {t["id"] for t in tracks}
    return {
        "tracks": tracks,
        "lyrics": [t for t in lyric_hits if t["id"] not in ids],
        "artists": db.query(
            "SELECT artist AS name, COUNT(*) AS tracks, MAX(cover) AS cover FROM tracks WHERE artist LIKE ? GROUP BY artist LIMIT 12",
            (like,),
        ),
        "albums": db.query(
            "SELECT album AS name, album_artist AS artist, MAX(cover) AS cover, MAX(year) AS year FROM tracks "
            "WHERE album != '' AND (album LIKE ? OR album_artist LIKE ?) GROUP BY album, album_artist LIMIT 12",
            (like, like),
        ),
        "playlists": db.query("SELECT id, name FROM playlists WHERE name LIKE ? LIMIT 12", (like,)),
    }


@router.get("/tracks/{track_id}")
def get_track(track_id: int):
    t = db.query_one(f"SELECT {TRACK_COLS}, source_url, path, size FROM tracks WHERE id=?", (track_id,))
    if not t:
        raise HTTPException(404, "Canción no encontrada")
    return t


class TrackPatch(BaseModel):
    title: str | None = None
    artist: str | None = None
    album: str | None = None
    album_artist: str | None = None
    genre: str | None = None
    year: int | None = None
    liked: bool | None = None
    lyrics_synced: str | None = None
    lyrics_plain: str | None = None


@router.patch("/tracks/{track_id}")
def patch_track(track_id: int, body: TrackPatch):
    fields = body.model_dump(exclude_unset=True)
    if not fields:
        return get_track(track_id)
    cols = ", ".join(f"{k}=?" for k in fields)
    db.execute(f"UPDATE tracks SET {cols} WHERE id=?", (*[int(v) if isinstance(v, bool) else v for v in fields.values()], track_id))
    return get_track(track_id)


@router.delete("/tracks/{track_id}")
def remove_track(track_id: int, delete_file: bool = True):
    if not delete_track(track_id, delete_file):
        raise HTTPException(404, "Canción no encontrada")
    return {"ok": True}


@router.get("/tracks/{track_id}/stream")
def stream(track_id: int):
    t = db.query_one("SELECT path FROM tracks WHERE id=?", (track_id,))
    if not t:
        raise HTTPException(404, "Canción no encontrada")
    path = (MUSIC_DIR / t["path"]).resolve()
    if not path.is_file() or MUSIC_DIR not in path.parents:
        raise HTTPException(404, "Archivo no encontrado")
    media_type = mimetypes.guess_type(path.name)[0] or "application/octet-stream"
    # FileResponse admite peticiones Range, así se puede saltar a cualquier punto de la canción.
    return FileResponse(path, media_type=media_type, headers={"Cache-Control": "private, max-age=604800"})


@router.get("/tracks/{track_id}/lyrics")
def lyrics(track_id: int):
    t = db.query_one("SELECT lyrics_synced, lyrics_plain FROM tracks WHERE id=?", (track_id,))
    if not t:
        raise HTTPException(404, "Canción no encontrada")
    return {"synced": t["lyrics_synced"], "plain": t["lyrics_plain"]}


@router.post("/tracks/{track_id}/lyrics/refresh")
def refresh_lyrics(track_id: int):
    from ..metadata import fetch_lyrics

    t = db.query_one("SELECT artist, title, album, duration FROM tracks WHERE id=?", (track_id,))
    if not t:
        raise HTTPException(404, "Canción no encontrada")
    res = fetch_lyrics(t["artist"], t["title"], t["album"], t["duration"])
    if res["synced"] or res["plain"]:
        db.execute("UPDATE tracks SET lyrics_synced=?, lyrics_plain=? WHERE id=?", (res["synced"], res["plain"], track_id))
    return res


class PlayBody(BaseModel):
    seconds: float = 0


@router.post("/tracks/{track_id}/played")
def played(track_id: int, body: PlayBody):
    db.execute("INSERT INTO plays (track_id, seconds) VALUES (?,?)", (track_id, body.seconds))
    db.execute("UPDATE tracks SET play_count=play_count+1, last_played=datetime('now') WHERE id=?", (track_id,))
    return {"ok": True}


@router.get("/covers/{name}")
def cover(name: str, size: str = "l"):
    if not name.isalnum():
        raise HTTPException(400, "Nombre inválido")
    p = cover_path(name, small=size == "s")
    if not p.is_file():
        raise HTTPException(404, "Carátula no encontrada")
    return FileResponse(p, media_type="image/jpeg", headers={"Cache-Control": "public, max-age=31536000, immutable"})


@router.get("/albums")
def albums():
    return db.query(
        """SELECT album AS name, album_artist AS artist, MAX(year) AS year, COUNT(*) AS tracks,
                  SUM(duration) AS duration, MAX(cover) AS cover, MAX(color) AS color, MAX(added_at) AS added_at
           FROM tracks WHERE album != '' GROUP BY album, album_artist ORDER BY album COLLATE NOCASE"""
    )


@router.get("/album")
def album(name: str, artist: str):
    tracks = db.query(
        f"SELECT {TRACK_COLS} FROM tracks WHERE album=? AND album_artist=? ORDER BY track_no, title COLLATE NOCASE",
        (name, artist),
    )
    if not tracks:
        raise HTTPException(404, "Álbum no encontrado")
    return {"name": name, "artist": artist, "tracks": tracks, "cover": tracks[0]["cover"], "color": tracks[0]["color"],
            "year": max((t["year"] or 0) for t in tracks) or None}


@router.get("/artists")
def artists():
    return db.query(
        """SELECT artist AS name, COUNT(*) AS tracks, COUNT(DISTINCT NULLIF(album,'')) AS albums,
                  MAX(cover) AS cover, SUM(play_count) AS plays
           FROM tracks GROUP BY artist ORDER BY artist COLLATE NOCASE"""
    )


@router.get("/artist")
def artist(name: str):
    tracks = db.query(f"SELECT {TRACK_COLS} FROM tracks WHERE artist=? OR album_artist=? ORDER BY play_count DESC, added_at DESC", (name, name))
    if not tracks:
        raise HTTPException(404, "Artista no encontrado")
    albums_ = db.query(
        "SELECT album AS name, album_artist AS artist, MAX(year) AS year, MAX(cover) AS cover, COUNT(*) AS tracks FROM tracks "
        "WHERE (artist=? OR album_artist=?) AND album != '' GROUP BY album, album_artist ORDER BY year DESC",
        (name, name),
    )
    return {"name": name, "tracks": tracks, "albums": albums_, "cover": tracks[0]["cover"], "color": tracks[0]["color"]}


SMART = {
    "liked": ("Tus favoritas", "liked=1", "added_at DESC"),
    "most-played": ("Las más escuchadas", "play_count>0", "play_count DESC"),
    "recent": ("Añadidas recientemente", "added_at >= datetime('now','-30 days')", "added_at DESC"),
    "history": ("Escuchadas hace poco", "last_played IS NOT NULL", "last_played DESC"),
    "unplayed": ("Aún sin escuchar", "play_count=0", "added_at DESC"),
    "forgotten": ("Olvidadas", "play_count>2 AND last_played < datetime('now','-60 days')", "play_count DESC"),
}


@router.get("/smart/{kind}")
def smart(kind: str):
    if kind not in SMART:
        raise HTTPException(404, "Lista no encontrada")
    name, where, order = SMART[kind]
    return {"id": kind, "name": name, "tracks": db.query(f"SELECT {TRACK_COLS} FROM tracks WHERE {where} ORDER BY {order} LIMIT 500")}


@router.get("/home")
def home():
    return {
        "recent_added": db.query(f"SELECT {TRACK_COLS} FROM tracks ORDER BY added_at DESC, id DESC LIMIT 20"),
        "recent_played": db.query(f"SELECT {TRACK_COLS} FROM tracks WHERE last_played IS NOT NULL ORDER BY last_played DESC LIMIT 20"),
        "top": db.query(f"SELECT {TRACK_COLS} FROM tracks WHERE play_count>0 ORDER BY play_count DESC LIMIT 10"),
        "playlists": db.query(
            """SELECT p.id, p.name, COUNT(pt.track_id) AS tracks,
                      (SELECT t.cover FROM playlist_tracks x JOIN tracks t ON t.id=x.track_id
                       WHERE x.playlist_id=p.id AND t.cover IS NOT NULL ORDER BY x.position LIMIT 1) AS cover
               FROM playlists p LEFT JOIN playlist_tracks pt ON pt.playlist_id=p.id
               GROUP BY p.id ORDER BY p.updated_at DESC LIMIT 12"""
        ),
        "albums": db.query(
            "SELECT album AS name, album_artist AS artist, MAX(cover) AS cover, MAX(added_at) AS added FROM tracks "
            "WHERE album != '' GROUP BY album, album_artist ORDER BY added DESC LIMIT 12"
        ),
        "stats": stats_summary(),
    }


def stats_summary():
    return db.query_one(
        "SELECT COUNT(*) AS tracks, COALESCE(SUM(duration),0) AS duration, COALESCE(SUM(size),0) AS size, "
        "COUNT(DISTINCT artist) AS artists, COUNT(DISTINCT NULLIF(album,'')) AS albums FROM tracks"
    )


@router.get("/stats")
def stats(days: int = 30):
    since = f"-{max(1, days)} days"
    return {
        "library": stats_summary(),
        "listened_seconds": db.query_one("SELECT COALESCE(SUM(seconds),0) AS s FROM plays WHERE played_at >= datetime('now', ?)", (since,))["s"],
        "plays": db.query_one("SELECT COUNT(*) AS n FROM plays WHERE played_at >= datetime('now', ?)", (since,))["n"],
        "top_tracks": db.query(
            f"SELECT {', '.join('t.' + c.strip() for c in TRACK_COLS.split(',')[:-1])}, COUNT(p.id) AS n FROM plays p JOIN tracks t ON t.id=p.track_id "
            "WHERE p.played_at >= datetime('now', ?) GROUP BY t.id ORDER BY n DESC LIMIT 10",
            (since,),
        ),
        "top_artists": db.query(
            "SELECT t.artist AS name, COUNT(p.id) AS n, MAX(t.cover) AS cover FROM plays p JOIN tracks t ON t.id=p.track_id "
            "WHERE p.played_at >= datetime('now', ?) GROUP BY t.artist ORDER BY n DESC LIMIT 10",
            (since,),
        ),
        "by_hour": db.query(
            "SELECT CAST(strftime('%H', played_at, 'localtime') AS INTEGER) AS hour, COUNT(*) AS n FROM plays "
            "WHERE played_at >= datetime('now', ?) GROUP BY hour ORDER BY hour",
            (since,),
        ),
    }


@router.post("/library/scan")
def scan():
    return scan_library()
