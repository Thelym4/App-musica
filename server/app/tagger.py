"""Lectura y escritura de etiquetas (ID3, MP4, Vorbis/Opus, FLAC) con mutagen."""
import base64
import logging
from pathlib import Path

import mutagen
from mutagen.flac import FLAC, Picture
from mutagen.id3 import APIC, ID3, TALB, TCON, TDRC, TIT2, TPE1, TPE2, TRCK, USLT, ID3NoHeaderError
from mutagen.mp4 import MP4, MP4Cover

log = logging.getLogger("onda.tags")


def write_tags(path: Path, meta: dict, cover_jpeg: bytes | None = None) -> None:
    ext = path.suffix.lower()
    lyrics = meta.get("lyrics_synced") or meta.get("lyrics_plain") or ""
    year = str(meta["year"]) if meta.get("year") else ""
    try:
        if ext == ".mp3":
            try:
                tags = ID3(path)
            except ID3NoHeaderError:
                tags = ID3()
            tags.delall("APIC")
            tags.add(TIT2(encoding=3, text=meta["title"]))
            tags.add(TPE1(encoding=3, text=meta["artist"]))
            tags.add(TALB(encoding=3, text=meta.get("album", "")))
            tags.add(TPE2(encoding=3, text=meta.get("album_artist") or meta["artist"]))
            if year:
                tags.add(TDRC(encoding=3, text=year))
            if meta.get("genre"):
                tags.add(TCON(encoding=3, text=meta["genre"]))
            if meta.get("track_no"):
                tags.add(TRCK(encoding=3, text=str(meta["track_no"])))
            if lyrics:
                tags.add(USLT(encoding=3, lang="spa", desc="", text=lyrics))
            if cover_jpeg:
                tags.add(APIC(encoding=3, mime="image/jpeg", type=3, desc="Cover", data=cover_jpeg))
            tags.save(path)
        elif ext in (".m4a", ".mp4", ".aac"):
            f = MP4(path)
            f["\xa9nam"] = meta["title"]
            f["\xa9ART"] = meta["artist"]
            f["\xa9alb"] = meta.get("album", "")
            f["aART"] = meta.get("album_artist") or meta["artist"]
            if year:
                f["\xa9day"] = year
            if meta.get("genre"):
                f["\xa9gen"] = meta["genre"]
            if meta.get("track_no"):
                f["trkn"] = [(int(meta["track_no"]), 0)]
            if lyrics:
                f["\xa9lyr"] = lyrics
            if cover_jpeg:
                f["covr"] = [MP4Cover(cover_jpeg, imageformat=MP4Cover.FORMAT_JPEG)]
            f.save()
        else:  # opus / ogg / flac -> comentarios Vorbis
            f = mutagen.File(path)
            if f is None:
                return
            if f.tags is None:
                f.add_tags()
            f["title"] = meta["title"]
            f["artist"] = meta["artist"]
            f["album"] = meta.get("album", "")
            f["albumartist"] = meta.get("album_artist") or meta["artist"]
            if year:
                f["date"] = year
            if meta.get("genre"):
                f["genre"] = meta["genre"]
            if meta.get("track_no"):
                f["tracknumber"] = str(meta["track_no"])
            if lyrics:
                f["lyrics"] = lyrics
            if cover_jpeg:
                pic = Picture()
                pic.type = 3
                pic.mime = "image/jpeg"
                pic.desc = "Cover"
                pic.data = cover_jpeg
                if isinstance(f, FLAC):
                    f.clear_pictures()
                    f.add_picture(pic)
                else:
                    f["metadata_block_picture"] = [base64.b64encode(pic.write()).decode("ascii")]
            f.save()
    except Exception as e:  # noqa: BLE001
        log.warning("No se pudieron escribir etiquetas en %s: %s", path, e)


def read_tags(path: Path) -> dict:
    """Lee etiquetas básicas, duración y carátula incrustada."""
    out = {"title": None, "artist": None, "album": "", "album_artist": "", "genre": "",
           "year": None, "track_no": None, "duration": 0.0, "lyrics": None, "cover": None}
    try:
        f = mutagen.File(path)
    except Exception:  # noqa: BLE001
        f = None
    if f is None:
        return out
    if f.info is not None:
        out["duration"] = float(getattr(f.info, "length", 0) or 0)

    try:
        easy = mutagen.File(path, easy=True)
    except Exception:  # noqa: BLE001
        easy = None
    if easy is not None and easy.tags:
        def first(key):
            v = easy.tags.get(key)
            return str(v[0]) if v else None
        out["title"] = first("title")
        out["artist"] = first("artist")
        out["album"] = first("album") or ""
        out["album_artist"] = first("albumartist") or ""
        out["genre"] = first("genre") or ""
        date = first("date") or ""
        out["year"] = int(date[:4]) if date[:4].isdigit() else None
        tn = (first("tracknumber") or "").split("/")[0]
        out["track_no"] = int(tn) if tn.isdigit() else None

    tags = f.tags
    try:
        if isinstance(tags, ID3):
            apic = tags.getall("APIC")
            if apic:
                out["cover"] = apic[0].data
            uslt = tags.getall("USLT")
            if uslt:
                out["lyrics"] = uslt[0].text
        elif isinstance(f, MP4):
            if tags and tags.get("covr"):
                out["cover"] = bytes(tags["covr"][0])
            if tags and tags.get("\xa9lyr"):
                out["lyrics"] = tags["\xa9lyr"][0]
        elif isinstance(f, FLAC):
            if f.pictures:
                out["cover"] = f.pictures[0].data
            if tags and tags.get("lyrics"):
                out["lyrics"] = tags["lyrics"][0]
        elif tags is not None:
            pics = tags.get("metadata_block_picture") if hasattr(tags, "get") else None
            if pics:
                out["cover"] = Picture(base64.b64decode(pics[0])).data
            lyr = tags.get("lyrics") if hasattr(tags, "get") else None
            if lyr:
                out["lyrics"] = lyr[0]
    except Exception as e:  # noqa: BLE001
        log.debug("Sin carátula/letra legible en %s: %s", path, e)
    return out
