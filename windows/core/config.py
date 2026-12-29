from __future__ import annotations

import json
import os
import sys
from dataclasses import asdict, dataclass, field
from pathlib import Path
from typing import List, Optional

from windows.core.i18n import normalize_language
from windows.core.models import (
    DEFAULT_AUDIO_QUALITY_CODE,
    DEFAULT_DOWNLOAD_FORMAT_CODE,
    EqPreset,
    get_audio_quality_option,
    get_download_option,
)


DEFAULT_EQ_PRESETS: List[EqPreset] = [
    EqPreset("Normal", [0, 0, 0, 0, 0]),
    EqPreset("Bass Boost", [7, 4, 0, 0, 1]),
    EqPreset("Vokal Jernih", [-3, 0, 5, 5, 2]),
    EqPreset("Pop", [-1, 2, 5, 3, -1]),
    EqPreset("Rock", [5, 3, -2, 3, 5]),
    EqPreset("Jazz", [4, 2, -2, 2, 4]),
    EqPreset("Klasik", [4, 3, -1, 3, 4]),
]

EQ_BAND_FREQS: List[tuple[str, int]] = [
    ("60 Hz", 60),
    ("230 Hz", 230),
    ("910 Hz", 910),
    ("3.6 kHz", 3600),
    ("14 kHz", 14000),
]


def default_app_data_dir() -> Path:
    base = os.environ.get("APPDATA") or str(Path.home() / "AppData" / "Roaming")
    return Path(base) / "AksesibelMusicPlayer"


def default_cache_dir() -> Path:
    base = os.environ.get("LOCALAPPDATA") or str(Path.home() / "AppData" / "Local")
    return Path(base) / "AksesibelMusicPlayer" / "cache"


def default_music_download_dir() -> Path:
    return Path.home() / "Music" / "Aksesibel Music Player"


@dataclass
class AppSettings:
    eq_enabled: bool = False
    eq_preset: str = "Normal"
    eq_bands: List[int] = field(default_factory=lambda: [0, 0, 0, 0, 0])
    volume_percent: int = 100
    pitch_semitones: float = 0.0
    audio_only_mode: bool = True
    audio_quality: str = DEFAULT_AUDIO_QUALITY_CODE
    auto_next_enabled: bool = True
    music_only_recommendations: bool = True
    announce_actions: bool = True
    language: str = "id"
    mvsep_api_token: str = ""
    download_folder: str = field(default_factory=lambda: str(default_music_download_dir()))
    download_format: str = DEFAULT_DOWNLOAD_FORMAT_CODE
    local_scan_folders: List[str] = field(default_factory=lambda: [str(Path.home() / "Music")])

    def normalized(self) -> "AppSettings":
        bands = [(int(v) if i < len(self.eq_bands) else 0) for i, v in enumerate(
            [self.eq_bands[j] if j < len(self.eq_bands) else 0 for j in range(5)]
        )]
        bands = [max(-12, min(12, b)) for b in bands]
        volume = max(0, min(200, int(self.volume_percent)))
        pitch = round(max(-6.0, min(6.0, float(self.pitch_semitones))) * 2.0) / 2.0
        return AppSettings(
            eq_enabled=bool(self.eq_enabled),
            eq_preset=self.eq_preset or "Normal",
            eq_bands=bands,
            volume_percent=volume,
            pitch_semitones=pitch,
            audio_only_mode=bool(self.audio_only_mode),
            audio_quality=get_audio_quality_option(self.audio_quality).code,
            auto_next_enabled=bool(self.auto_next_enabled),
            music_only_recommendations=bool(self.music_only_recommendations),
            announce_actions=bool(self.announce_actions),
            language=normalize_language(self.language),
            mvsep_api_token=str(self.mvsep_api_token or "").strip(),
            download_folder=self.download_folder or str(default_music_download_dir()),
            download_format=get_download_option(self.download_format).code,
            local_scan_folders=list(self.local_scan_folders) if self.local_scan_folders else [str(Path.home() / "Music")],
        )


def resolve_mvsep_token(settings: Optional[AppSettings] = None) -> str:
    """Resolves MVSEP API token from settings, env var, bundled secrets, or dev local.properties."""
    if settings and settings.mvsep_api_token.strip():
        return settings.mvsep_api_token.strip()

    env_tok = os.environ.get("MVSEP_API_TOKEN", "").strip()
    if env_tok:
        return env_tok

    repo_root = Path(__file__).resolve().parents[2]
    candidate_secrets: List[Path] = []
    meipass = getattr(sys, "_MEIPASS", None)
    if meipass:
        mp = Path(meipass)
        candidate_secrets.extend([mp / "windows" / "local_secrets.json", mp / "local_secrets.json"])
    if getattr(sys, "frozen", False):
        exe_dir = Path(sys.executable).resolve().parent
        candidate_secrets.extend([exe_dir / "local_secrets.json", exe_dir / "_internal" / "windows" / "local_secrets.json"])
    candidate_secrets.extend([
        default_app_data_dir() / "local_secrets.json",
        repo_root / "windows" / "local_secrets.json",
    ])

    for secret_path in candidate_secrets:
        if secret_path.exists():
            try:
                data = json.loads(secret_path.read_text(encoding="utf-8-sig"))
                tok = str(data.get("MVSEP_API_TOKEN", "")).strip()
                if tok:
                    return tok
            except Exception:
                pass

    local_props = repo_root / "android" / "local.properties"
    if local_props.exists():
        try:
            for line in local_props.read_text(encoding="utf-8").splitlines():
                stripped = line.strip()
                if stripped.startswith("MVSEP_API_TOKEN="):
                    val = stripped.split("=", 1)[1].strip()
                    if val:
                        return val
        except Exception:
            pass

    return ""


class ConfigStore:
    def __init__(self, config_dir: Optional[Path] = None) -> None:
        self.config_dir = Path(config_dir) if config_dir else default_app_data_dir()
        self.config_dir.mkdir(parents=True, exist_ok=True)
        self.settings_path = self.config_dir / "settings.json"
        self.settings = self.load()

    def load(self) -> AppSettings:
        if not self.settings_path.exists():
            return AppSettings().normalized()
        try:
            raw = json.loads(self.settings_path.read_text(encoding="utf-8"))
            if not isinstance(raw, dict):
                return AppSettings().normalized()
            allowed = AppSettings().__dict__.keys()
            filtered = {k: v for k, v in raw.items() if k in allowed}
            return AppSettings(**filtered).normalized()
        except Exception:
            return AppSettings().normalized()

    def save(self, settings: Optional[AppSettings] = None) -> AppSettings:
        if settings is not None:
            self.settings = settings.normalized()
        else:
            self.settings = self.settings.normalized()
        self.settings_path.write_text(
            json.dumps(asdict(self.settings), indent=2, ensure_ascii=False),
            encoding="utf-8",
        )
        return self.settings
