from __future__ import annotations

import hashlib
from pathlib import Path
from typing import Iterable, List

from mutagen import File as MutagenFile

from windows.core.models import LocalFolder, Song, format_duration

SUPPORTED_EXTENSIONS = {".mp3", ".m4a", ".flac", ".wav", ".ogg", ".opus"}
SUPPORTED_AUDIO_EXTENSIONS = SUPPORTED_EXTENSIONS | {".aac", ".wma"}
SUPPORTED_VIDEO_EXTENSIONS = {".mp4", ".mkv", ".webm", ".mov", ".avi"}
SUPPORTED_MEDIA_EXTENSIONS = SUPPORTED_AUDIO_EXTENSIONS | SUPPORTED_VIDEO_EXTENSIONS


def song_from_local_file(file_path: str | Path) -> tuple[Song, bool]:
    """Builds `(Song, audio_only)` from any supported local audio or video file."""
    path = Path(file_path).resolve()
    song = _read_song_metadata(path)
    is_audio_only = path.suffix.lower() not in SUPPORTED_VIDEO_EXTENSIONS
    return song, is_audio_only


def scan_local_folders(root_paths: Iterable[str | Path]) -> List[LocalFolder]:
    """Scans user music folders and groups audio files by directory."""
    folders_by_dir: dict[Path, List[Song]] = {}

    for root in root_paths:
        base = Path(root)
        if not base.exists() or not base.is_dir():
            continue
        for file_path in base.rglob("*"):
            if not file_path.is_file():
                continue
            if file_path.suffix.lower() not in SUPPORTED_EXTENSIONS:
                continue
            song = _read_song_metadata(file_path)
            folders_by_dir.setdefault(file_path.parent, []).append(song)

    result: List[LocalFolder] = []
    for folder_path in sorted(folders_by_dir.keys(), key=lambda p: p.name.lower()):
        songs = sorted(folders_by_dir[folder_path], key=lambda s: s.title.lower())
        result.append(
            LocalFolder(
                path=str(folder_path),
                name=folder_path.name or str(folder_path),
                songs=songs,
            )
        )
    return result


def _read_song_metadata(file_path: Path) -> Song:
    title = file_path.stem
    artist = file_path.parent.name or "Musik Lokal"
    dur_sec = 0
    try:
        audio = MutagenFile(str(file_path), easy=True)
        if audio is not None:
            if audio.info and getattr(audio.info, "length", 0):
                dur_sec = int(audio.info.length)
            tags = audio.tags or {}
            t = tags.get("title")
            a = tags.get("artist")
            if t and str(t[0]).strip():
                title = str(t[0]).strip()
            if a and str(a[0]).strip():
                artist = str(a[0]).strip()
    except Exception:
        pass

    digest = hashlib.sha1(str(file_path).lower().encode("utf-8")).hexdigest()[:12]
    return Song(
        id=f"local_{digest}",
        title=title,
        artist=artist,
        duration=format_duration(dur_sec),
        duration_seconds=dur_sec,
        local_file_path=str(file_path),
        is_downloaded=True,
    )
