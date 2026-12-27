from __future__ import annotations

import logging
import math
import os
import sys
import threading
from pathlib import Path
from typing import Callable, Dict, List, Optional

from windows.core.config import EQ_BAND_FREQS

logger = logging.getLogger("kiffly.mpv")


class MpvUnavailableError(RuntimeError):
    """Raised when libmpv-2.dll / mpv DLL is not present on the machine."""


def build_eq_filter(bands_db: List[int], enabled: bool) -> str:
    """Builds an FFmpeg 5-band parametric peaking EQ filter string for mpv `af`."""
    if not enabled:
        return ""
    parts: List[str] = []
    for idx, (_label, freq_hz) in enumerate(EQ_BAND_FREQS):
        gain = max(-12, min(12, int(bands_db[idx]) if idx < len(bands_db) else 0))
        if gain != 0:
            parts.append(f"equalizer=f={freq_hz}:t=q:w=1.2:g={gain}")
    return ",".join(parts)


def build_volume_filter(volume_percent: int) -> str:
    """Builds independent per-app software volume DSP filter (0% = silent, 100% = normal, 200% = boosted + limiter)."""
    pct = max(0, min(200, int(volume_percent)))
    if pct <= 0:
        return "volume=0"
    if pct < 100:
        gain = round((pct / 100.0) ** 1.6, 4)
        return f"volume={gain}"
    if pct == 100:
        return ""
    linear_gain = 1.0 + ((pct - 100) / 100.0) * 1.5
    gain_db = round(20.0 * math.log10(linear_gain), 2)
    return f"volume={gain_db}dB,alimiter=limit=0.95:attack=5:release=50"


def build_pitch_filter(pitch_semitones: float) -> str:
    """Builds tempo-preserving pitch shift filter using rubberband."""
    snapped = round(max(-6.0, min(6.0, float(pitch_semitones))) * 2.0) / 2.0
    if abs(snapped) < 0.01:
        return ""
    scale = round(2.0 ** (snapped / 12.0), 6)
    return f"rubberband=pitch-scale={scale}"


def build_audio_filter_chain(
    eq_enabled: bool,
    bands_db: List[int],
    volume_percent: int = 100,
    pitch_semitones: float = 0.0,
) -> str:
    """Combines pitch, EQ, and independent app volume filters in clean Float32 order."""
    filters: List[str] = []
    pitch_f = build_pitch_filter(pitch_semitones)
    if pitch_f:
        filters.append(pitch_f)
    eq_f = build_eq_filter(bands_db, eq_enabled)
    if eq_f:
        filters.append(eq_f)
    vol_f = build_volume_filter(volume_percent)
    if vol_f:
        filters.append(vol_f)
    return ",".join(filters)


def _prepare_mpv_dll_search_paths() -> None:
    windows_dir = Path(__file__).resolve().parents[1]
    candidates = [
        windows_dir / "bin",
        windows_dir,
        Path(getattr(sys, "_MEIPASS", "")) if hasattr(sys, "_MEIPASS") else None,
    ]
    path_parts = os.environ.get("PATH", "").split(os.pathsep)
    for folder in candidates:
        if folder and folder.exists():
            s = str(folder)
            if s not in path_parts:
                path_parts.insert(0, s)
            if hasattr(os, "add_dll_directory"):
                try:
                    os.add_dll_directory(s)
                except OSError:
                    pass
    os.environ["PATH"] = os.pathsep.join(path_parts)


class MpvPlayerEngine:
    """Wrapper around python-mpv with live DSP filters (EQ, Booster, Pitch) and audio/video toggle."""

    def __init__(
        self,
        on_end_file: Optional[Callable[[str], None]] = None,
        on_position_update: Optional[Callable[[float, float], None]] = None,
    ) -> None:
        self._lock = threading.RLock()
        self._on_end_file = on_end_file
        self._on_position_update = on_position_update
        self._mpv = None
        self._is_playing = False
        self._has_media = False
        self._current_position = 0.0
        self._duration = 0.0
        self._audio_only = True
        self._video_wid: Optional[int] = None
        self._play_call_seq = 0
        self._started_seq = 0
        self._last_af_chain: Optional[str] = None
        self._last_pos_emit: float = -1.0
        self._last_pos_int: int = -1

    def set_video_window_id(self, wid: Optional[int]) -> None:
        """Sets the embedded native HWND for libmpv video rendering inside MainFrame."""
        with self._lock:
            self._video_wid = int(wid) if wid else None
            if self._mpv is not None and self._video_wid:
                try:
                    self._mpv.wid = str(self._video_wid)
                except Exception as exc:
                    logger.warning("Failed setting mpv wid=%s: %s", self._video_wid, exc)

    def _ensure_mpv(self):
        if self._mpv is not None:
            return self._mpv
        _prepare_mpv_dll_search_paths()
        try:
            import mpv
        except OSError as exc:
            raise MpvUnavailableError(
                "Library libmpv-2.dll tidak ditemukan. Letakkan libmpv-2.dll di folder windows/bin/."
            ) from exc
        except ImportError as exc:
            raise MpvUnavailableError(
                "Paket python-mpv belum terpasang di environment Python."
            ) from exc

        mpv_kwargs = dict(
            ytdl=False,
            vid="no" if self._audio_only else "auto",
            audio_display="no",
            keep_open="no",
            volume=100,
            audio_buffer=0.5,
            audio_stream_silence="yes",
            gapless_audio="yes",
            cache="yes",
            cache_secs=120,
            cache_pause="yes",
            cache_pause_initial="yes",
            cache_pause_wait=1.5,
            demuxer_max_bytes="64M",
            demuxer_max_back_bytes="24M",
            demuxer_readahead_secs=60,
            network_timeout=20,
            stream_lavf_o="reconnect=1,reconnect_streamed=1,reconnect_at_eof=1,reconnect_delay_max=5",
        )
        if self._video_wid:
            mpv_kwargs["wid"] = str(self._video_wid)
        player = mpv.MPV(**mpv_kwargs)

        @player.property_observer("time-pos")
        def _on_time(_name, value):
            if value is not None:
                pos = max(0.0, float(value))
                self._current_position = pos
                pos_int = int(pos)
                if pos_int != self._last_pos_int or abs(pos - self._last_pos_emit) >= 0.45:
                    self._last_pos_int = pos_int
                    self._last_pos_emit = pos
                    if self._on_position_update:
                        self._on_position_update(pos, self._duration)

        @player.property_observer("duration")
        def _on_dur(_name, value):
            if value is not None and value > 0:
                self._duration = float(value)

        @player.property_observer("pause")
        def _on_pause(_name, value):
            if value is not None:
                self._is_playing = not bool(value)

        @player.event_callback("start-file")
        def _on_start(_event):
            self._started_seq += 1

        @player.event_callback("end-file")
        def _on_eof(event):
            if self._started_seq < self._play_call_seq:
                return
            data = getattr(event, "data", None)
            if data is None and isinstance(event, dict):
                data = event.get("data")
            eof_reason = getattr(data, "reason", None)
            if eof_reason is None and isinstance(data, dict):
                eof_reason = data.get("reason")
            reason_str = str(eof_reason).upper()
            if eof_reason == 0 or reason_str.endswith("EOF"):
                self._is_playing = False
                if self._on_end_file:
                    self._on_end_file("eof")
            elif eof_reason == 4 or reason_str.endswith("ERROR"):
                file_err = getattr(data, "file_error", None)
                if file_err is None and isinstance(data, dict):
                    file_err = data.get("file_error")
                logger.warning("mpv end-file error (%s): %s", eof_reason, file_err)
                self._is_playing = False
                if self._on_end_file:
                    self._on_end_file("error")

        self._mpv = player
        return player

    @property
    def is_playing(self) -> bool:
        return self._is_playing

    @property
    def has_media(self) -> bool:
        return self._has_media

    @property
    def position_seconds(self) -> float:
        return self._current_position

    @property
    def duration_seconds(self) -> float:
        return self._duration

    def play_media(
        self,
        source: str,
        user_agent: Optional[str] = None,
        http_headers: Optional[Dict[str, str]] = None,
        extra_audio_url: Optional[str] = None,
        audio_only: bool = True,
        start_seconds: float = 0.0,
        eq_enabled: bool = False,
        bands_db: Optional[List[int]] = None,
        volume_percent: int = 100,
        pitch_semitones: float = 0.0,
    ) -> None:
        with self._lock:
            self._audio_only = audio_only
            player = self._ensure_mpv()
            player.vid = "no" if audio_only else "auto"
            try:
                player.audio_files = [extra_audio_url] if (extra_audio_url and not audio_only) else []
            except Exception:
                pass
            if user_agent:
                player.user_agent = user_agent
            extra_fields = [
                f"{k}: {v}"
                for k, v in (http_headers or {}).items()
                if k.lower() != "user-agent" and v
            ]
            try:
                player.http_header_fields = extra_fields
            except Exception:
                pass
            self.apply_dsp(
                eq_enabled=eq_enabled,
                bands_db=bands_db or [0, 0, 0, 0, 0],
                volume_percent=volume_percent,
                pitch_semitones=pitch_semitones,
            )
            player.pause = False
            player.start = max(0.0, float(start_seconds))
            self._current_position = max(0.0, float(start_seconds))
            self._last_pos_emit = -1.0
            self._last_pos_int = -1
            self._duration = 0.0
            self._has_media = True
            self._is_playing = True
            self._play_call_seq += 1
            player.play(source)

    def apply_dsp(
        self,
        eq_enabled: bool,
        bands_db: List[int],
        volume_percent: int = 100,
        pitch_semitones: float = 0.0,
    ) -> str:
        chain = build_audio_filter_chain(
            eq_enabled=eq_enabled,
            bands_db=bands_db,
            volume_percent=volume_percent,
            pitch_semitones=pitch_semitones,
        )
        with self._lock:
            if self._mpv is not None and chain != self._last_af_chain:
                try:
                    # Keep OS/WASAPI mixer at 100%; volume scaling is strictly internal DSP
                    self._mpv.volume = 100
                    self._mpv.af = chain
                    self._last_af_chain = chain
                except Exception as exc:
                    logger.warning("Failed setting mpv af=%r: %s", chain, exc)
        return chain

    def set_audio_only(self, audio_only: bool) -> None:
        with self._lock:
            self._audio_only = audio_only
            if self._mpv is not None:
                self._mpv.vid = "no" if audio_only else "auto"

    def toggle_play_pause(self) -> bool:
        with self._lock:
            if self._mpv is None:
                return False
            paused = bool(self._mpv.pause)
            self._mpv.pause = not paused
            self._is_playing = paused
            return self._is_playing

    def pause(self) -> None:
        with self._lock:
            if self._mpv is not None:
                self._mpv.pause = True
                self._is_playing = False

    def resume(self) -> None:
        with self._lock:
            if self._mpv is not None:
                self._mpv.pause = False
                self._is_playing = True

    def stop(self) -> None:
        with self._lock:
            if self._mpv is not None:
                try:
                    self._mpv.command("stop")
                except Exception:
                    pass
                try:
                    self._mpv.audio_files = []
                    self._mpv.vid = "no"
                except Exception:
                    pass
            self._audio_only = True
            self._is_playing = False
            self._has_media = False
            self._current_position = 0.0

    def seek_to(self, seconds: float) -> None:
        with self._lock:
            if self._mpv is not None:
                target = max(0.0, float(seconds))
                if self._duration > 0:
                    target = min(target, self._duration)
                self._mpv.seek(target, reference="absolute")
                self._current_position = target

    def seek_relative(self, delta_seconds: float) -> float:
        with self._lock:
            next_pos = max(0.0, self._current_position + float(delta_seconds))
            if self._duration > 0:
                next_pos = min(next_pos, self._duration)
            if self._mpv is not None:
                self._mpv.seek(next_pos, reference="absolute")
            self._current_position = next_pos
            return next_pos

    def shutdown(self) -> None:
        with self._lock:
            if self._mpv is not None:
                try:
                    self._mpv.terminate()
                except Exception:
                    pass
                self._mpv = None
