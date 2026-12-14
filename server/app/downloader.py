"""Cola de descargas en segundo plano (yt-dlp + Spotify + metadatos + letras)."""
import json
import logging
import re
import shutil
import tempfile
import threading
import time
from pathlib import Path

import yt_dlp

from . import db, metadata
from .config import AUDIO_FORMAT, CONCURRENT_DOWNLOADS, TMP_DIR, YTDLP_COOKIES
from .library import add_to_playlist, add_track, find_duplicate
from .tagger import read_tags, write_tags

log = logging.getLogger("onda.dl")

URL_RE = re.compile(r"^(https?://|spotify:)", re.IGNORECASE)
_BAD_WORDS = ("live", "en vivo", "cover", "karaoke", "instrumental", "remix", "8d", "slowed", "sped up", "nightcore", "reaction")


class Cancelled(Exception):
    pass


class _QuietLogger:
    def debug(self, msg):
        pass

    def info(self, msg):
        pass

    def warning(self, msg):
        log.debug("yt-dlp: %s", msg)

    def error(self, msg):
        log.info("yt-dlp: %s", msg)


def _base_opts() -> dict:
    opts = {
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "logger": _QuietLogger(),
        "socket_timeout": 30,
        "retries": 5,
        "fragment_retries": 5,
    }
    if YTDLP_COOKIES and Path(YTDLP_COOKIES).is_file():
        opts["cookiefile"] = YTDLP_COOKIES
    return opts


class DownloadManager:
    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._wake = threading.Event()
        self._save_lock = threading.Lock()
        self._cancel: set[int] = set()
        self.version = 0  # Aumenta con cada cambio, para que el cliente se entere por SSE.
        self._threads: list[threading.Thread] = []

    # ------------------------------------------------------------------ cola
    def start(self) -> None:
        for i in range(CONCURRENT_DOWNLOADS):
            t = threading.Thread(target=self._worker, name=f"dl-{i}", daemon=True)
            t.start()
            self._threads.append(t)

    def _bump(self) -> None:
        self.version += 1

    def enqueue(self, text: str, playlist_id: int | None = None, new_playlist: str | None = None, *, selected: bool = False) -> list[int]:
        """Añade a la cola una o varias líneas (enlaces o búsquedas por nombre)."""
        if new_playlist:
            playlist_id = db.execute("INSERT INTO playlists (name) VALUES (?)", (new_playlist.strip(),))
        ids = []
        for line in re.split(r"[\n\r]+", text):
            line = line.strip()
            if not line:
                continue
            kind = "resolve" if not selected and URL_RE.match(line) else "track"
            ids.append(db.execute(
                "INSERT INTO downloads (kind, input, title, playlist_id, meta) VALUES (?,?,?,?,?)",
                (kind, line, None if kind == "resolve" else line, playlist_id,
                 json.dumps({"selected": True}) if selected else None),
            ))
        self._bump()
        self._wake.set()
        return ids

    def retry(self, job_id: int) -> None:
        db.execute("UPDATE downloads SET status='queued', progress=0, message=NULL WHERE id=? AND status IN ('error','skipped')", (job_id,))
        self._bump()
        self._wake.set()

    def cancel(self, job_id: int) -> None:
        row = db.query_one("SELECT status FROM downloads WHERE id=?", (job_id,))
        if not row:
            return
        if row["status"] == "running":
            self._cancel.add(job_id)
        else:
            db.execute("DELETE FROM downloads WHERE id=?", (job_id,))
        self._bump()

    def clear_finished(self) -> None:
        db.execute("DELETE FROM downloads WHERE status IN ('done','skipped')")
        self._bump()

    def _update(self, job_id: int, **fields) -> None:
        if not fields:
            return
        cols = ", ".join(f"{k}=?" for k in fields)
        db.execute(f"UPDATE downloads SET {cols}, updated_at=datetime('now') WHERE id=?", (*fields.values(), job_id))
        self._bump()

    def _claim(self) -> dict | None:
        with self._lock:
            job = db.query_one("SELECT * FROM downloads WHERE status='queued' ORDER BY (kind='track'), id LIMIT 1")
            if job:
                db.execute("UPDATE downloads SET status='running', progress=0 WHERE id=?", (job["id"],))
                self._bump()
            return job

    def _worker(self) -> None:
        while True:
            job = self._claim()
            if not job:
                self._wake.wait(3)
                self._wake.clear()
                continue
            try:
                if job["kind"] == "resolve":
                    self._resolve(job)
                else:
                    self._download_track(job)
            except Exception as e:  # noqa: BLE001
                if isinstance(e, Cancelled) or job["id"] in self._cancel:
                    db.execute("DELETE FROM downloads WHERE id=?", (job["id"],))
                    self._bump()
                    continue
                log.exception("Error en descarga %s", job["id"])
                msg = str(e).replace("ERROR: ", "")
                if "Sign in to confirm" in msg or "429" in msg:
                    msg = "YouTube ha bloqueado temporalmente la descarga (prueba más tarde o configura cookies). " + msg[:200]
                self._update(job["id"], status="error", message=msg[:500])
            finally:
                self._cancel.discard(job["id"])

    # -------------------------------------------------------- resolución
    def _resolve(self, job: dict) -> None:
        """Convierte un enlace en una o varias tareas de pista (playlists, álbumes, Spotify...)."""
        url = job["input"]
        playlist_id = job["playlist_id"]
        if metadata.is_spotify(url):
            data = metadata.spotify_resolve(url)
            if data["type"] == "playlist" and not playlist_id:
                playlist_id = db.execute("INSERT INTO playlists (name, source_url) VALUES (?,?)", (data["name"], url))
            entries = [(None, t) for t in data["tracks"]]
            title = f"Spotify · {data['name']}"
        else:
            with yt_dlp.YoutubeDL({**_base_opts(), "extract_flat": "in_playlist", "skip_download": True}) as ydl:
                info = ydl.extract_info(url, download=False)
            if info.get("_type") not in ("playlist", "multi_video"):
                # Es una sola canción: convertimos esta misma tarea.
                self._update(job["id"], kind="track", title=info.get("title") or url)
                job = {**job, "kind": "track", "title": info.get("title")}
                self._download_track(job)
                return
            name = info.get("title") or "Playlist importada"
            if not playlist_id and not re.search(r"/(album|sets)/", url):
                playlist_id = db.execute("INSERT INTO playlists (name, source_url) VALUES (?,?)", (name, url))
            entries = []
            for e in info.get("entries") or []:
                if not e:
                    continue
                link = e.get("url") or e.get("webpage_url")
                if link and not URL_RE.match(link) and e.get("ie_key") == "Youtube":
                    link = f"https://www.youtube.com/watch?v={link}"
                if link:
                    entries.append((link, {"title_hint": e.get("title")}))
            title = name

        for pos, (link, hint) in enumerate(entries):
            label = hint.get("title_hint") or (f"{hint.get('artist', '')} - {hint.get('title', '')}".strip(" -") if hint else link)
            db.execute(
                "INSERT INTO downloads (kind, input, meta, title, playlist_id, position) VALUES ('track',?,?,?,?,?)",
                (link or label, json.dumps(hint, ensure_ascii=False), label, playlist_id, pos),
            )
        self._update(job["id"], status="done", progress=1, title=title,
                     message=f"{len(entries)} canciones añadidas a la cola")
        self._wake.set()

    # ------------------------------------------------------------ búsqueda
    def _candidates(self, query: str, duration: float | None, prefix: str) -> list[tuple[str, float | None]]:
        """Busca en un sitio (ytsearch / scsearch) y devuelve [(url, duración)] ordenados del mejor al peor."""
        with yt_dlp.YoutubeDL({**_base_opts(), "extract_flat": True, "skip_download": True}) as ydl:
            info = ydl.extract_info(f"{prefix}:{query}", download=False)
        entries = [e for e in (info.get("entries") or []) if e]
        q = query.lower()

        def score(e):
            t = (e.get("title") or "").lower()
            s = metadata.similarity(query, t) * 3
            s -= sum(1.5 for w in _BAD_WORDS if w in t and w not in q)
            if "topic" in (e.get("channel") or e.get("uploader") or "").lower():
                s += 1  # Canales "Artista - Topic" = audio oficial
            if "audio" in t:
                s += 0.3
            d = e.get("duration")
            if duration and d:
                s -= min(abs(d - duration) / 10, 4)
            return s

        out = []
        for e in sorted(entries, key=score, reverse=True):
            url = e.get("url") or e.get("webpage_url")
            if url and not URL_RE.match(url):
                url = f"https://www.youtube.com/watch?v={url}"
            if url:
                out.append((url, e.get("duration")))
        return out

    # ------------------------------------------------------------ descarga
    def _download_track(self, job: dict) -> None:
        job_id = job["id"]
        hint = json.loads(job["meta"]) if job.get("meta") else {}
        hint = {k: v for k, v in hint.items() if v}

        def link_existing(track_id: int, reason: str):
            if job["playlist_id"]:
                add_to_playlist(job["playlist_id"], track_id, job["position"])
            self._update(job_id, status="skipped", progress=1, track_id=track_id, message=reason)

        # 1) Si conocemos artista y título (Spotify), comprobar duplicados antes de buscar.
        if hint.get("title") and hint.get("artist"):
            dup = find_duplicate(hint["artist"], hint["title"])
            if dup:
                return link_existing(dup["id"], "Ya estaba en tu biblioteca")

        src = job["input"]
        if URL_RE.match(src) and not metadata.is_spotify(src):
            return self._attempt(job, src, hint, link_existing, None)

        # 2) Búsqueda por nombre: probamos varios resultados de YouTube y, si fallan, de SoundCloud.
        query = f"{hint['artist']} - {hint['title']}" if hint.get("title") else src
        self._update(job_id, message="Buscando…", title=query)
        errors = []
        for prefix, label in (("ytsearch6", "YouTube"), ("scsearch8", "SoundCloud")):
            try:
                cands = self._candidates(query, hint.get("duration"), prefix)
            except Exception as e:  # noqa: BLE001
                errors.append(f"{label}: {e}")
                continue
            for url, cand_duration in cands[:3]:
                if job_id in self._cancel:
                    raise Cancelled()
                try:
                    return self._attempt(job, url, hint, link_existing, hint.get("duration") or cand_duration)
                except yt_dlp.utils.DownloadError as e:
                    errors.append(f"{label}: {e}")
                    log.info("Falló %s (%s), probando otro resultado", url, str(e)[:120])
                    self._update(job_id, message=f"Probando otra fuente ({label})…", progress=0)
                    if label == "YouTube" and ("Sign in" in str(e) or "429" in str(e)):
                        break  # YouTube nos está bloqueando: no insistir, pasar a SoundCloud
        unique = list(dict.fromkeys(e.replace("ERROR: ", "") for e in errors))
        raise RuntimeError(f"No se pudo descargar «{query}». " + " | ".join(unique[-2:])[:400])

    def _attempt(self, job, src, hint, link_existing, expected_duration) -> None:
        workdir = Path(tempfile.mkdtemp(prefix=f"job{job['id']}_", dir=TMP_DIR))
        try:
            self._fetch_and_store(job, src, hint, workdir, link_existing, expected_duration)
        finally:
            shutil.rmtree(workdir, ignore_errors=True)

    def _fetch_and_store(self, job, src, hint, workdir: Path, link_existing, expected_duration=None) -> None:
        job_id = job["id"]
        last = {"t": 0.0}

        def progress_hook(d):
            if job_id in self._cancel:
                raise Cancelled()
            if d["status"] == "downloading":
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                if total and time.monotonic() - last["t"] > 0.5:
                    last["t"] = time.monotonic()
                    speed = d.get("speed") or 0
                    self._update(job_id, progress=round(d["downloaded_bytes"] / total * 0.85, 3),
                                 message=f"Descargando · {speed / 1048576:.1f} MB/s" if speed else "Descargando")
            elif d["status"] == "finished":
                self._update(job_id, progress=0.87, message="Convirtiendo audio…")

        pp = {"key": "FFmpegExtractAudio", "preferredcodec": AUDIO_FORMAT}
        if AUDIO_FORMAT == "mp3":
            pp["preferredquality"] = "0"
        opts = {
            **_base_opts(),
            "format": "bestaudio[acodec=opus]/bestaudio/best",
            "outtmpl": str(workdir / "audio.%(ext)s"),
            "noplaylist": True,
            "writethumbnail": True,
            "progress_hooks": [progress_hook],
            "postprocessors": [pp, {"key": "FFmpegThumbnailsConvertor", "format": "jpg", "when": "before_dl"}],
        }
        with yt_dlp.YoutubeDL(opts) as ydl:
            info = ydl.extract_info(src, download=False)
            if info.get("_type") == "playlist":
                info = next((e for e in info.get("entries") or [] if e), None)
                if not info:
                    raise RuntimeError("El enlace no contiene audio")
            source_id = f"{info.get('extractor_key', 'web')}:{info.get('id')}"
            formats = info.get("formats") or []
            if formats and all("preview" in (f.get("format_id") or "") for f in formats):
                raise yt_dlp.utils.DownloadError("Solo hay disponible una vista previa de 30 s")
            if expected_duration and expected_duration > 60 and (info.get("duration") or 0) < expected_duration * 0.6:
                raise yt_dlp.utils.DownloadError("El audio encontrado es demasiado corto (¿vista previa?)")
            existing = db.query_one("SELECT id FROM tracks WHERE source_id=?", (source_id,))
            if existing:
                return link_existing(existing["id"], "Ya estaba en tu biblioteca")
            self._update(job_id, title=info.get("title"), message="Descargando")
            info = ydl.process_ie_result(info, download=True)

        audio = next((p for p in workdir.iterdir() if p.stem == "audio" and p.suffix.lower() not in (".jpg", ".webp", ".png", ".part")), None)
        if audio is None:
            raise RuntimeError("No se generó el archivo de audio")
        real = read_tags(audio)["duration"]
        reference = expected_duration or info.get("duration") or 0
        if real and reference > 60 and real < reference * 0.6:
            raise yt_dlp.utils.DownloadError(f"El audio descargado dura {real:.0f} s (¿vista previa?)")
        info["duration"] = real or info.get("duration")

        self._update(job_id, progress=0.92, message="Etiquetando…")

        # 3) Metadatos base.
        if hint.get("title"):
            artist, title = hint["artist"], hint["title"]
        elif info.get("track") and (info.get("artists") or info.get("artist") or info.get("creator")):
            artists = info.get("artists")
            artist = ", ".join(artists) if artists else (info.get("artist") or info.get("creator"))
            title = info["track"]
        else:
            artist, title = metadata.split_artist_title(info.get("title", "Sin título"), info.get("uploader") or info.get("channel") or "")
        artist = metadata.clean_artist(artist.split(",")[0] if "," in artist and len(artist) > 60 else artist)
        duration = float(info.get("duration") or 0)

        # Una toma elegida expresamente puede tener el mismo título. El source_id
        # exacto ya se ha comprobado antes de descargar el audio.
        dup = None if hint.get("selected") else find_duplicate(artist, title)
        if dup:
            return link_existing(dup["id"], "Ya estaba en tu biblioteca")

        meta = {
            "title": title,
            "artist": artist,
            "album": hint.get("album") or info.get("album") or "",
            "album_artist": "",
            "year": info.get("release_year"),
            "genre": info.get("genre") or "",
            "track_no": info.get("track_number"),
            "duration": duration,
            "source_url": info.get("webpage_url") or src,
            "source_id": source_id,
        }

        # 4) Enriquecer con iTunes (álbum, género, año, carátula HD).
        extra = metadata.itunes_lookup(artist, title, duration) or {}
        if extra.get("genre"):
            meta["genre"] = extra["genre"]  # Los géneros de iTunes son más fiables que las etiquetas de los usuarios
        for key in ("album", "album_artist", "year", "track_no"):
            if not meta.get(key) and extra.get(key):
                meta[key] = extra[key]
        if not meta["album"]:
            meta["track_no"] = None

        # 5) Carátula: Spotify > iTunes > miniatura del vídeo.
        cover = None
        for url in (hint.get("cover_url"), extra.get("cover_url")):
            if url and (data := metadata.download_bytes(url)):
                cover = metadata.save_cover(data)
                if cover:
                    break
        if not cover:
            thumb = next((p for p in workdir.iterdir() if p.suffix.lower() in (".jpg", ".webp", ".png")), None)
            if thumb:
                cover = metadata.save_cover(thumb.read_bytes())

        # 6) Letras sincronizadas.
        lyrics = metadata.fetch_lyrics(artist, title, meta["album"], duration)
        meta["lyrics_synced"], meta["lyrics_plain"] = lyrics["synced"], lyrics["plain"]

        write_tags(audio, meta, cover[2] if cover else None)
        # Dos descargas pueden terminar a la vez con el mismo título o incluso la misma URL.
        with self._save_lock:
            existing = db.query_one("SELECT id FROM tracks WHERE source_id=?", (source_id,))
            if existing:
                return link_existing(existing["id"], "Ya estaba en tu biblioteca")
            track_id = add_track(audio, meta, cover[:2] if cover else None)
        if job["playlist_id"]:
            add_to_playlist(job["playlist_id"], track_id, job["position"])
        self._update(job_id, status="done", progress=1, track_id=track_id, title=f"{artist} - {title}", message=None)


manager = DownloadManager()
