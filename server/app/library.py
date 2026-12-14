"""Gestión de la biblioteca: alta de canciones, escaneo de la carpeta de música y utilidades."""
import logging
import re
import shutil
from pathlib import Path

from . import db
from .config import AUDIO_EXTENSIONS, COVERS_DIR, MUSIC_DIR
from .metadata import normalize, save_cover, split_artist_title
from .tagger import read_tags

log = logging.getLogger("onda.library")

_BAD = re.compile(r'[<>:"/\\|?*\x00-\x1f]')


def safe_name(s: str, fallback: str = "Desconocido") -> str:
    s = _BAD.sub("_", (s or "").strip()).strip(" .")
    return (s or fallback)[:120]


def target_path(meta: dict, ext: str) -> Path:
    folder = MUSIC_DIR / safe_name(meta.get("album_artist") or meta["artist"]) / safe_name(meta.get("album") or "Singles", "Singles")
    folder.mkdir(parents=True, exist_ok=True)
    base = safe_name(meta["title"], "Pista")
    if meta.get("track_no") and meta.get("album"):
        base = f"{int(meta['track_no']):02d} {base}"
    candidate = folder / f"{base}{ext}"
    n = 2
    while candidate.exists():
        candidate = folder / f"{base} ({n}){ext}"
        n += 1
    return candidate


def find_duplicate(artist: str, title: str) -> dict | None:
    """Busca una canción ya existente con mismo artista y título (normalizados)."""
    nt = normalize(title)
    if not nt:
        return None
    na = normalize(artist)
    first_word = nt.split()[0]
    for row in db.query("SELECT id, title, artist FROM tracks WHERE title LIKE ? COLLATE NOCASE", (f"%{first_word}%",)):
        if normalize(row["title"]) == nt:
            ra = normalize(row["artist"])
            if not na or not ra or na in ra or ra in na or na.split()[0] == ra.split()[0]:
                return row
    return None


def add_track(src: Path, meta: dict, cover: tuple[str, str] | None, move: bool = True) -> int:
    """Mueve el archivo a la biblioteca y lo registra. Devuelve el id de la pista."""
    dest = target_path(meta, src.suffix.lower()) if move else src
    if move:
        shutil.move(str(src), dest)
    rel = str(dest.relative_to(MUSIC_DIR))
    return db.execute(
        """INSERT INTO tracks (title, artist, album, album_artist, year, genre, track_no, duration, path,
                               format, size, cover, color, source_url, source_id, lyrics_synced, lyrics_plain)
           VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
        (
            meta["title"], meta["artist"], meta.get("album", ""), meta.get("album_artist") or meta["artist"],
            meta.get("year"), meta.get("genre", ""), meta.get("track_no"), meta.get("duration", 0), rel,
            dest.suffix.lstrip(".").lower(), dest.stat().st_size, cover[0] if cover else None,
            cover[1] if cover else None, meta.get("source_url"), meta.get("source_id"),
            meta.get("lyrics_synced"), meta.get("lyrics_plain"),
        ),
    )


def add_to_playlist(playlist_id: int, track_id: int, position: float | None = None) -> None:
    if position is None:
        row = db.query_one("SELECT COALESCE(MAX(position), 0) + 1 AS p FROM playlist_tracks WHERE playlist_id=?", (playlist_id,))
        position = row["p"]
    db.execute(
        "INSERT OR IGNORE INTO playlist_tracks (playlist_id, track_id, position) VALUES (?,?,?)",
        (playlist_id, track_id, position),
    )
    db.execute("UPDATE playlists SET updated_at=datetime('now') WHERE id=?", (playlist_id,))


def delete_track(track_id: int, delete_file: bool = True) -> bool:
    row = db.query_one("SELECT path, cover FROM tracks WHERE id=?", (track_id,))
    if not row:
        return False
    db.execute("DELETE FROM tracks WHERE id=?", (track_id,))
    if delete_file:
        p = MUSIC_DIR / row["path"]
        try:
            p.unlink(missing_ok=True)
            # Eliminar carpetas vacías (álbum / artista).
            for parent in (p.parent, p.parent.parent):
                if parent != MUSIC_DIR and parent.is_dir() and not any(parent.iterdir()):
                    parent.rmdir()
        except OSError as e:
            log.warning("No se pudo borrar %s: %s", p, e)
    if row["cover"] and not db.query_one("SELECT 1 FROM tracks WHERE cover=?", (row["cover"],)):
        for suffix in ("", "_s"):
            (COVERS_DIR / f"{row['cover']}{suffix}.jpg").unlink(missing_ok=True)
    return True


def scan_library(*, prune: bool = True) -> dict:
    """Sincroniza la base de datos con la carpeta de música (añade archivos sueltos, quita huérfanos)."""
    known = {r["path"]: r["id"] for r in db.query("SELECT id, path FROM tracks")}
    added = removed = 0
    seen = set()
    for f in MUSIC_DIR.rglob("*"):
        if not f.is_file() or f.suffix.lower() not in AUDIO_EXTENSIONS or f.name.startswith("."):
            continue
        rel = str(f.relative_to(MUSIC_DIR))
        seen.add(rel)
        if rel in known:
            continue
        tags = read_tags(f)
        if tags["title"]:
            artist, title = tags["artist"] or "Desconocido", tags["title"]
        else:
            artist, title = split_artist_title(f.stem, f.parent.parent.name if f.parent != MUSIC_DIR else "")
        cover = None
        if tags["cover"]:
            saved = save_cover(tags["cover"])
            cover = saved[:2] if saved else None
        lyrics = tags["lyrics"] or None
        synced = lyrics if lyrics and re.search(r"\[\d{1,2}:\d{2}", lyrics) else None
        meta = {
            "title": title, "artist": artist, "album": tags["album"], "album_artist": tags["album_artist"] or artist,
            "year": tags["year"], "genre": tags["genre"], "track_no": tags["track_no"], "duration": tags["duration"],
            "lyrics_synced": synced, "lyrics_plain": None if synced else lyrics,
        }
        try:
            add_track(f, meta, cover, move=False)
            added += 1
        except Exception as e:  # noqa: BLE001
            log.warning("No se pudo añadir %s: %s", f, e)
    for rel, tid in known.items():
        if prune and rel not in seen:
            db.execute("DELETE FROM tracks WHERE id=?", (tid,))
            removed += 1
    if added or removed:
        log.info("Escaneo: %d añadidas, %d eliminadas", added, removed)
    return {"added": added, "removed": removed}
