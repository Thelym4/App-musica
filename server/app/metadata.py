"""Metadatos: limpieza de títulos, iTunes (álbum/género/carátula HD), letras (LRCLIB) y Spotify."""
import hashlib
import io
import json
import logging
import re
import unicodedata
from difflib import SequenceMatcher
from pathlib import Path

import httpx
from PIL import Image

from .config import COVERS_DIR

log = logging.getLogger("onda.meta")

UA = "Onda/1.0 (self-hosted music server)"
_http = httpx.Client(timeout=15, follow_redirects=True, headers={"User-Agent": UA})

# ---------------------------------------------------------------------------
# Limpieza de títulos
# ---------------------------------------------------------------------------
_JUNK = re.compile(
    r"\s*[\(\[【](?:[^)\]】]*?\b(?:official|oficial|video|vídeo|videoclip|audio|lyrics?|letra|"
    r"visualizer|visualiser|hd|hq|4k|mv|m/v|clip|en vivo|music video|lyric video|full album)\b[^)\]】]*?)[\)\]】]",
    re.IGNORECASE,
)
_TRAIL = re.compile(r"\s*[|｜]\s*.*$")


def clean_title(title: str) -> str:
    t = _JUNK.sub("", title or "")
    t = _TRAIL.sub("", t)
    t = re.sub(r"\s{2,}", " ", t)
    return t.strip(" -–—_")


def clean_artist(artist: str) -> str:
    a = re.sub(r"\s*-\s*Topic$", "", artist or "", flags=re.IGNORECASE)
    a = re.sub(r"VEVO$", "", a).strip()
    return a


def split_artist_title(raw_title: str, uploader: str) -> tuple[str, str]:
    """'Artista - Canción (Official Video)' -> ('Artista', 'Canción')."""
    t = clean_title(raw_title)
    for sep in (" - ", " – ", " — ", " | "):
        if sep in t:
            artist, title = t.split(sep, 1)
            if artist.strip() and title.strip():
                return artist.strip(), clean_title(title)
    return clean_artist(uploader) or "Desconocido", t


def normalize(s: str) -> str:
    s = unicodedata.normalize("NFKD", s or "").encode("ascii", "ignore").decode().lower()
    s = re.sub(r"\(.*?\)|\[.*?\]", " ", s)
    s = re.sub(r"\b(feat|ft|featuring)\b.*", " ", s)
    return re.sub(r"[^a-z0-9]+", " ", s).strip()


def similarity(a: str, b: str) -> float:
    a, b = normalize(a), normalize(b)
    if not a or not b:
        return 0.0
    if a == b or a in b or b in a:
        return 1.0
    return SequenceMatcher(None, a, b).ratio()


# ---------------------------------------------------------------------------
# iTunes Search API (gratuita, sin clave): álbum, género, año y carátula HD
# ---------------------------------------------------------------------------
def itunes_lookup(artist: str, title: str, duration: float | None = None) -> dict | None:
    try:
        r = _http.get(
            "https://itunes.apple.com/search",
            params={"term": f"{artist} {title}", "entity": "song", "limit": 8},
        )
        r.raise_for_status()
        results = r.json().get("results", [])
    except Exception as e:  # noqa: BLE001
        log.info("iTunes no disponible: %s", e)
        return None

    best, best_score = None, 0.0
    for res in results:
        ts = similarity(title, res.get("trackName", ""))
        ars = similarity(artist, res.get("artistName", ""))
        if ts < 0.75 or ars < 0.5:
            continue
        score = ts * 2 + ars
        if duration and res.get("trackTimeMillis"):
            diff = abs(res["trackTimeMillis"] / 1000 - duration)
            score -= min(diff / 30, 1.5)
        if score > best_score:
            best, best_score = res, score
    if not best:
        return None
    art = best.get("artworkUrl100", "")
    return {
        "album": re.sub(r"\s*-\s*(Single|EP)$", "", best.get("collectionName", "")),
        "album_artist": best.get("collectionArtistName") or best.get("artistName", ""),
        "genre": best.get("primaryGenreName", ""),
        "year": int(best["releaseDate"][:4]) if best.get("releaseDate") else None,
        "track_no": best.get("trackNumber"),
        "cover_url": art.replace("100x100bb", "1200x1200bb") if art else None,
    }


# ---------------------------------------------------------------------------
# Letras (LRCLIB: gratuita, letras sincronizadas)
# ---------------------------------------------------------------------------
def fetch_lyrics(artist: str, title: str, album: str = "", duration: float | None = None) -> dict:
    params = {"artist_name": artist, "track_name": title}
    if album:
        params["album_name"] = album
    if duration:
        params["duration"] = int(round(duration))
    try:
        r = _http.get("https://lrclib.net/api/get", params=params)
        if r.status_code == 200:
            d = r.json()
            if d.get("syncedLyrics") or d.get("plainLyrics"):
                return {"synced": d.get("syncedLyrics"), "plain": d.get("plainLyrics")}
        r = _http.get("https://lrclib.net/api/search", params={"track_name": title, "artist_name": artist})
        if r.status_code == 200:
            candidates = r.json()
            if duration:
                candidates.sort(key=lambda c: abs((c.get("duration") or 0) - duration))
            for c in candidates[:5]:
                if similarity(title, c.get("trackName", "")) >= 0.75 and (c.get("syncedLyrics") or c.get("plainLyrics")):
                    return {"synced": c.get("syncedLyrics"), "plain": c.get("plainLyrics")}
    except Exception as e:  # noqa: BLE001
        log.info("LRCLIB no disponible: %s", e)
    return {"synced": None, "plain": None}


# ---------------------------------------------------------------------------
# Carátulas
# ---------------------------------------------------------------------------
def download_bytes(url: str) -> bytes | None:
    try:
        r = _http.get(url)
        r.raise_for_status()
        return r.content
    except Exception as e:  # noqa: BLE001
        log.info("No se pudo descargar %s: %s", url, e)
        return None


def save_cover(data: bytes) -> tuple[str, str, bytes] | None:
    """Recorta a cuadrado, guarda versión grande (1000px) y miniatura (300px).

    Devuelve (nombre, color_dominante_hex, jpeg_grande) o None si la imagen no es válida.
    """
    try:
        img = Image.open(io.BytesIO(data)).convert("RGB")
    except Exception:  # noqa: BLE001
        return None
    w, h = img.size
    side = min(w, h)
    # Miniaturas de vídeo 16:9 con bandas negras: recortar el centro.
    img = img.crop(((w - side) // 2, (h - side) // 2, (w - side) // 2 + side, (h - side) // 2 + side))
    big = img.resize((min(side, 1000),) * 2, Image.LANCZOS)
    buf = io.BytesIO()
    big.save(buf, "JPEG", quality=90)
    jpeg = buf.getvalue()
    name = hashlib.sha1(jpeg).hexdigest()[:20]
    (COVERS_DIR / f"{name}.jpg").write_bytes(jpeg)
    img.resize((300, 300), Image.LANCZOS).save(COVERS_DIR / f"{name}_s.jpg", "JPEG", quality=85)
    return name, dominant_color(img), jpeg


def dominant_color(img: Image.Image) -> str:
    small = img.resize((48, 48)).quantize(colors=6, method=Image.Quantize.MEDIANCUT)
    palette = small.getpalette()
    counts = sorted(small.getcolors(), reverse=True)
    best, best_score = (120, 120, 200), -1.0
    for count, idx in counts:
        r, g, b = palette[idx * 3: idx * 3 + 3]
        mx, mn = max(r, g, b), min(r, g, b)
        sat = (mx - mn) / mx if mx else 0
        lum = (r * 299 + g * 587 + b * 114) / 1000
        # Preferir colores vivos que no sean ni casi negros ni casi blancos.
        score = count * (0.3 + sat) * (0.2 if lum < 35 or lum > 235 else 1)
        if score > best_score:
            best, best_score = (r, g, b), score
    return "#%02x%02x%02x" % best


# ---------------------------------------------------------------------------
# Spotify (sin credenciales: se leen los datos públicos de la página "embed")
# ---------------------------------------------------------------------------
SPOTIFY_RE = re.compile(r"open\.spotify\.com/(?:intl-[a-z]{2}/)?(track|album|playlist)/([A-Za-z0-9]+)")


def is_spotify(url: str) -> bool:
    return bool(SPOTIFY_RE.search(url)) or url.startswith("spotify:")


def spotify_resolve(url: str) -> dict:
    """Devuelve {'type','name','cover_url','tracks':[{title, artist, album, duration, cover_url}]}."""
    if url.startswith("spotify:"):
        _, kind, sid = url.split(":")[:3]
    else:
        m = SPOTIFY_RE.search(url)
        if not m:
            raise ValueError("Enlace de Spotify no reconocido")
        kind, sid = m.groups()

    r = _http.get(
        f"https://open.spotify.com/embed/{kind}/{sid}",
        headers={"User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131 Safari/537.36"},
    )
    r.raise_for_status()
    m = re.search(r'<script id="__NEXT_DATA__" type="application/json">(.*?)</script>', r.text, re.S)
    if not m:
        raise ValueError("Spotify ha cambiado su página; no se pudieron leer los datos")
    entity = json.loads(m.group(1))["props"]["pageProps"]["state"]["data"]["entity"]

    def biggest(images):
        images = images or []
        return max(images, key=lambda i: i.get("maxWidth") or 0)["url"] if images else None

    cover = biggest(((entity.get("visualIdentity") or {}).get("image")) or (entity.get("coverArt") or {}).get("sources"))
    name = entity.get("name") or entity.get("title") or "Spotify"

    if kind == "track":
        artists = ", ".join(a["name"] for a in entity.get("artists", [])) or entity.get("subtitle", "")
        tracks = [{
            "title": entity.get("title") or name,
            "artist": artists,
            "album": "",
            "duration": (entity.get("duration") or 0) / 1000,
            "cover_url": cover,
        }]
    else:
        tracks = []
        for t in entity.get("trackList", []):
            tracks.append({
                "title": t.get("title", ""),
                "artist": (t.get("subtitle") or "").replace(" ", " "),
                "album": name if kind == "album" else "",
                "duration": (t.get("duration") or 0) / 1000,
                "cover_url": cover if kind == "album" else None,
            })
    return {"type": kind, "name": name, "cover_url": cover, "tracks": tracks}


def cover_path(name: str, small: bool = False) -> Path:
    return COVERS_DIR / f"{name}{'_s' if small else ''}.jpg"
