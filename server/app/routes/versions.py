"""Búsqueda sin descargas. Los proveedores no comparten credenciales entre sí."""
import concurrent.futures as futures
import functools
import itertools
import re
import threading
import time
from urllib.parse import urlparse

import httpx
import requests
import yt_dlp
from fastapi import APIRouter, Depends, HTTPException, Query
from ytmusicapi import YTMusic

from .. import db
from ..auth import require_auth
from ..downloader import _base_opts

router = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])
SOURCES = ("YouTube", "YouTube Music", "SoundCloud", "Dailymotion")
PAGE = 10
_pool = futures.ThreadPoolExecutor(max_workers=8, thread_name_prefix="versions")
_slots = threading.BoundedSemaphore(3)
TYPES = [
    ("Remix", r"remix|rework|mashup|bootleg"),
    ("En directo", r"\blive\b|en vivo|en directo|concert"),
    ("Acústica", r"ac[oúu]stic|unplugged"),
    ("Instrumental", r"instrumental|karaoke"),
    ("Cover", r"\bcover\b|versión de"),
    ("Velocidad", r"sped up|slowed|nightcore"),
    ("Remasterizada", r"remaster"),
    ("Radio edit", r"radio edit|single edit"),
    ("Extendida", r"extended|long version"),
    ("Videoclip", r"official (music )?video|video oficial"),
    ("Audio", r"official audio|audio oficial|topic$"),
]


def version(title, artist, source, seconds, url, key):
    if not title or not url:
        return None
    artist = artist or ""
    kind = next((name for name, rx in TYPES if re.search(rx, title + " " + artist, re.I)), "Pista")
    duration = max(0, round(float(seconds or 0)))
    if source == "SoundCloud" and duration == 30:
        kind = "Posible avance de 30 s"
    return dict(title=title[:350], artist=artist[:200], source=source, duration=duration,
                url=url, source_id=key, kind=kind)


class _Session(requests.Session):
    def request(self, *args, **kwargs):
        kwargs["timeout"] = (4, 7)
        return super().request(*args, **kwargs)


def _search(source: str, query: str, page: int):
    offset = (page - 1) * PAGE
    limit = offset + PAGE + 1
    if source == "Dailymotion":
        response = httpx.get("https://api.dailymotion.com/videos", params={
            "search": query, "fields": "id,title,duration,owner.screenname", "page": page, "limit": PAGE,
        }, timeout=7)
        response.raise_for_status()
        data = response.json()
        rows = [version(t["title"], t.get("owner.screenname"), source, t.get("duration"),
                        "https://www.dailymotion.com/video/" + t["id"], "Dailymotion:" + t["id"])
                for t in data["list"] if re.fullmatch(r"[a-zA-Z0-9]+", t["id"])]
        return rows, data.get("has_more", False)
    if source == "YouTube Music":
        with _Session() as session:
            items = YTMusic(requests_session=session).search(query, filter="songs", limit=limit)
        entries = [version(t.get("title"), ", ".join(a["name"] for a in t.get("artists") or []),
                           source, t.get("duration_seconds"),
                           "https://music.youtube.com/watch?v=" + t["videoId"], "Youtube:" + t["videoId"])
                   for t in items[offset:limit] if re.fullmatch(r"[\w-]{11}", t.get("videoId") or "")]
        return entries[:PAGE], len(items) >= limit

    yt = source == "YouTube"
    opts = {**_base_opts(), "extract_flat": True, "skip_download": True,
            "playliststart": offset + 1, "playlistend": limit, "socket_timeout": 6,
            "retries": 0, "extractor_retries": 0}
    if not yt:
        opts.pop("cookiefile", None)
    with yt_dlp.YoutubeDL(opts) as ydl:
        info = ydl.extract_info(f"{'yt' if yt else 'sc'}search{limit}:{query}", download=False)
    entries = list(info.get("entries") or [])
    rows = []
    for item in entries[:PAGE]:
        if not item or item.get("live_status") in {"is_live", "is_upcoming"}:
            continue
        key = str(item.get("id") or "")
        if yt:
            if not re.fullmatch(r"[\w-]{11}", key):
                continue
            url = "https://www.youtube.com/watch?v=" + key
        else:
            url = item.get("webpage_url") or item.get("url") or ""
            parsed = urlparse(url)
            if parsed.scheme != "https" or parsed.netloc not in {"soundcloud.com", "www.soundcloud.com", "api.soundcloud.com"}:
                continue
        rows.append(version(item.get("title"), item.get("channel") or item.get("uploader"),
                            source, item.get("duration"), url, ("Youtube:" if yt else "Soundcloud:") + key))
    return rows, len(entries) > PAGE


@functools.lru_cache(maxsize=160)
def cached(source, q, page, period):
    return _search(source, q, page)


@router.get("/versions")
def versions(q: str = Query(min_length=1, max_length=180), page: int = Query(1, ge=1, le=50),
             source: str = ""):
    query = " ".join(q.split())
    if not query or source and source not in SOURCES:
        raise HTTPException(400, "Comprueba la búsqueda y la fuente.")
    if not _slots.acquire(blocking=False):
        raise HTTPException(429, "Hay varias búsquedas en curso. Inténtalo en unos segundos.")
    try:
        tasks = {s: _pool.submit(cached, s, query, page, int(time.monotonic() / 300))
                 for s in SOURCES if not source or source == s}
        done, pending = futures.wait(tasks.values(), timeout=14)
        for task in pending:
            task.cancel()
        results, errors, more = [], [], False
        for name, task in tasks.items():
            if task not in done or task.exception():
                errors.append(name)
                continue
            rows, has_more = task.result()
            results.append(rows)
            more |= bool(has_more)
        items, seen = [], set()
        for group in itertools.zip_longest(*results):
            for row in group:
                if not row or row["url"] in seen:
                    continue
                seen.add(row["url"])
                items.append(dict(row))
        if items:
            marks = ",".join("?" for _ in items)
            matches = db.query(f"SELECT source_id,id FROM tracks WHERE source_id IN ({marks})",
                               tuple(row["source_id"] for row in items))
            existing = {row["source_id"]: row["id"] for row in matches}
            for row in items:
                row["track_id"] = existing.get(row.pop("source_id"))
        return {"items": items, "sources": SOURCES, "errors": errors,
                "page": page, "more": more and page < 50}
    finally:
        _slots.release()
