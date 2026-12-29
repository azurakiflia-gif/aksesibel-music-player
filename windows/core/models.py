from __future__ import annotations

from dataclasses import dataclass, field
from enum import Enum
from typing import List, Optional


class RepeatMode(str, Enum):
    OFF = "OFF"
    ONE = "ONE"
    ALL = "ALL"


@dataclass(frozen=True)
class Song:
    id: str
    title: str
    artist: str = "YouTube Music"
    duration: str = "00:00"
    duration_seconds: int = 0
    thumbnail_url: str = ""
    local_file_path: Optional[str] = None
    is_downloaded: bool = False
    channel_id: str = ""

    @property
    def is_local(self) -> bool:
        return bool(self.local_file_path) and (self.is_downloaded or self.id.startswith("local_"))


@dataclass(frozen=True)
class EqBandState:
    index: int
    label: str
    freq_hz: int
    level_db: int = 0


@dataclass(frozen=True)
class EqPreset:
    name: str
    gains_db: List[int]


@dataclass(frozen=True)
class PlaylistSummary:
    id: int
    name: str
    created_at: int
    song_count: int = 0


@dataclass
class LocalFolder:
    path: str
    name: str
    songs: List[Song] = field(default_factory=list)


@dataclass(frozen=True)
class DownloadOption:
    code: str
    label: str
    ext: str
    bitrate_kbps: int = 0
    is_video: bool = False


DOWNLOAD_OPTIONS: List[DownloadOption] = [
    DownloadOption("mp3_128", "Audio MP3 (128 kbps - Hemat)", "mp3", bitrate_kbps=128, is_video=False),
    DownloadOption("mp3_192", "Audio MP3 (192 kbps - Standar)", "mp3", bitrate_kbps=192, is_video=False),
    DownloadOption("mp3_320", "Audio MP3 (320 kbps - Kualitas Tinggi)", "mp3", bitrate_kbps=320, is_video=False),
    DownloadOption("m4a", "Audio Asli (M4A)", "m4a", bitrate_kbps=0, is_video=False),
    DownloadOption("mp4", "Video MP4 (HD)", "mp4", bitrate_kbps=0, is_video=True),
]
DEFAULT_DOWNLOAD_FORMAT_CODE = "mp3_192"


def get_download_option(code: str) -> DownloadOption:
    cleaned = (code or "").strip().lower()
    for opt in DOWNLOAD_OPTIONS:
        if opt.code == cleaned:
            return opt
    return DOWNLOAD_OPTIONS[1]


@dataclass(frozen=True)
class AudioQualityOption:
    code: str
    label: str
    max_abr: int = 0


AUDIO_QUALITY_OPTIONS: List[AudioQualityOption] = [
    AudioQualityOption("auto", "Otomatis (Standar Stabil)", max_abr=0),
    AudioQualityOption("high", "Tinggi (Kualitas Terbaik / HD)", max_abr=0),
    AudioQualityOption("medium", "Sedang (~128 kbps - Lancar)", max_abr=145),
    AudioQualityOption("low", "Hemat Data (~48-80 kbps)", max_abr=80),
]
DEFAULT_AUDIO_QUALITY_CODE = "auto"


def get_audio_quality_option(code: str) -> AudioQualityOption:
    cleaned = (code or "").strip().lower()
    for opt in AUDIO_QUALITY_OPTIONS:
        if opt.code == cleaned:
            return opt
    return AUDIO_QUALITY_OPTIONS[0]


@dataclass(frozen=True)
class MvsepModelOption:
    id: str
    category: str
    name: str
    sep_type: int
    opt1: Optional[int]
    opt2: Optional[int]
    desc: str


@dataclass(frozen=True)
class StemResult:
    id: str
    label: str
    filename: str
    size_bytes: int
    url: str


@dataclass(frozen=True)
class SeparationJobResult:
    job_id: str
    title: str
    model_name: str
    category: str
    stems: List[StemResult]


def format_duration(seconds: int | float | None) -> str:
    if seconds is None or seconds <= 0:
        return "00:00"
    total = int(seconds)
    m, s = divmod(total, 60)
    h, m = divmod(m, 60)
    if h > 0:
        return f"{h:02d}:{m:02d}:{s:02d}"
    return f"{m:02d}:{s:02d}"
