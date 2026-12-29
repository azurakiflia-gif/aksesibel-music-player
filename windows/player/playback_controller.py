from __future__ import annotations

import logging
import threading
from typing import Callable, List, Optional, Tuple

from windows.core.config import ConfigStore, DEFAULT_EQ_PRESETS
from windows.core.models import RepeatMode, Song, format_duration
from windows.core.speech_announce import SpeechAnnouncer
from windows.core.storage import LocalStorage
from windows.player.mpv_engine import MpvPlayerEngine, MpvUnavailableError
from windows.player.queue_manager import QueueManager
from windows.services.downloader import DownloadService
from windows.services.mvsep_service import MvsepService
from windows.services.youtube_account_service import YouTubeAccountService
from windows.services.youtube_auth import YouTubeAuthManager
from windows.services.youtube_service import ResolvedAudioStream, YouTubeService

logger = logging.getLogger("kiffly.controller")


class PlaybackController:
    """Coordinates audio playback, DSP settings, queue management, prefetching, and screen reader speech."""

    def __init__(
        self,
        config_store: Optional[ConfigStore] = None,
        storage: Optional[LocalStorage] = None,
        youtube: Optional[YouTubeService] = None,
        engine: Optional[MpvPlayerEngine] = None,
        announcer: Optional[SpeechAnnouncer] = None,
    ) -> None:
        self.config = config_store or ConfigStore()
        self.storage = storage or LocalStorage()
        self.youtube_auth = YouTubeAuthManager()
        self.youtube_account = YouTubeAccountService(self.youtube_auth)
        self.youtube = youtube or YouTubeService(account_service=self.youtube_account)
        if hasattr(self.youtube, "preferred_audio_quality"):
            self.youtube.preferred_audio_quality = self.config.settings.audio_quality
        self.downloader = DownloadService(self.config, self.storage, self.youtube)
        self.mvsep = MvsepService(self.config, self.youtube)
        self.queue = QueueManager()
        self.announcer = announcer or SpeechAnnouncer(enabled=self.config.settings.announce_actions)
        self.engine = engine or MpvPlayerEngine(
            on_end_file=lambda reason: self._handle_track_finished(reason),
            on_position_update=lambda pos, dur: self._notify_position(pos, dur),
        )

        self._state_listeners: List[Callable[[], None]] = []
        self._pos_listeners: List[Callable[[float, float], None]] = []
        self._error_listeners: List[Callable[[str], None]] = []
        self._play_token = 0
        self._retried_tokens: set[int] = set()
        self._cache_timer: Optional[threading.Timer] = None
        self._active_audio_only: bool = self.config.settings.audio_only_mode
        self._lock = threading.RLock()

    def add_state_listener(self, cb: Callable[[], None]) -> None:
        self._state_listeners.append(cb)

    def remove_state_listener(self, cb: Callable[[], None]) -> None:
        try:
            self._state_listeners.remove(cb)
        except ValueError:
            pass

    def add_position_listener(self, cb: Callable[[float, float], None]) -> None:
        self._pos_listeners.append(cb)

    def remove_position_listener(self, cb: Callable[[float, float], None]) -> None:
        try:
            self._pos_listeners.remove(cb)
        except ValueError:
            pass

    def add_error_listener(self, cb: Callable[[str], None]) -> None:
        self._error_listeners.append(cb)

    def _notify_state(self) -> None:
        for cb in list(self._state_listeners):
            try:
                cb()
            except Exception:
                pass

    def _notify_position(self, pos: float, dur: float) -> None:
        for cb in list(self._pos_listeners):
            try:
                cb(pos, dur)
            except Exception:
                pass

    def _notify_error(self, message: str) -> None:
        self.announcer.announce(message)
        for cb in list(self._error_listeners):
            try:
                cb(message)
            except Exception:
                pass

    def play_song(
        self,
        song: Song,
        announce: bool = True,
        audio_only: Optional[bool] = None,
    ) -> None:
        self.queue.play_song_immediately(song)
        self._start_playback(song, announce=announce, audio_only=audio_only)

    def play_queue(
        self,
        songs: List[Song],
        start_index: int = 0,
        audio_only: Optional[bool] = None,
    ) -> None:
        selected = self.queue.set_queue(songs, start_index=start_index)
        if selected:
            self._start_playback(selected, announce=True, audio_only=audio_only)

    def _cancel_cache_timer(self) -> None:
        if self._cache_timer is not None:
            try:
                self._cache_timer.cancel()
            except Exception:
                pass
            self._cache_timer = None

    def _schedule_deferred_cache(
        self,
        song_id: str,
        token: int,
        stream: Optional[ResolvedAudioStream] = None,
    ) -> None:
        def _run() -> None:
            with self._lock:
                if token != self._play_token:
                    return
            fut = self.youtube.ensure_cached_async(song_id, stream=stream)
            if fut is not None:
                fut.add_done_callback(lambda _f: self._prefetch_upcoming())
            else:
                self._prefetch_upcoming()

        with self._lock:
            self._cancel_cache_timer()
            # Give mpv 5 seconds of uncontested bandwidth to fill its 60s readahead buffer first
            timer = threading.Timer(5.0, _run)
            timer.daemon = True
            self._cache_timer = timer
            timer.start()

    def _start_playback(
        self,
        song: Song,
        announce: bool = True,
        audio_only: Optional[bool] = None,
    ) -> None:
        effective_audio_only = (
            self.config.settings.audio_only_mode if audio_only is None else bool(audio_only)
        )
        with self._lock:
            self._play_token += 1
            token = self._play_token
            self._active_audio_only = effective_audio_only
            self._retried_tokens.discard(token)
            self._cancel_cache_timer()

        self.storage.record_playback(song)
        if announce:
            mode_txt = "Memutar" if effective_audio_only else "Memutar video"
            self.announcer.announce(f"{mode_txt} {song.title}, {song.artist}")
        self._notify_state()

        threading.Thread(
            target=self._resolve_and_play_worker,
            args=(song, token, effective_audio_only),
            daemon=True,
        ).start()

    def _resolve_and_play_worker(
        self,
        song: Song,
        token: int,
        audio_only: bool = True,
    ) -> None:
        settings = self.config.settings
        try:
            if song.is_local and song.local_file_path:
                self.engine.play_media(
                    source=song.local_file_path,
                    audio_only=audio_only,
                    eq_enabled=settings.eq_enabled,
                    bands_db=settings.eq_bands,
                    volume_percent=settings.volume_percent,
                    pitch_semitones=settings.pitch_semitones,
                )
                self._prefetch_upcoming()
                self._notify_state()
                return

            if audio_only:
                cached = self.youtube.get_cached_file(song.id)
                if cached is not None:
                    with self._lock:
                        if token != self._play_token:
                            return
                    self.engine.play_media(
                        source=str(cached),
                        audio_only=True,
                        eq_enabled=settings.eq_enabled,
                        bands_db=settings.eq_bands,
                        volume_percent=settings.volume_percent,
                        pitch_semitones=settings.pitch_semitones,
                    )
                    self._prefetch_upcoming()
                    self._notify_state()
                    return

            stream = self.youtube.resolve_stream(song.id, audio_only=audio_only)
            with self._lock:
                if token != self._play_token:
                    return
            if stream is None:
                self._notify_error(f"Gagal memuat stream untuk {song.title}.")
                return

            self.engine.play_media(
                source=stream.url,
                user_agent=stream.user_agent,
                http_headers=stream.http_headers,
                extra_audio_url=stream.extra_audio_url,
                audio_only=audio_only,
                eq_enabled=settings.eq_enabled,
                bands_db=settings.eq_bands,
                volume_percent=settings.volume_percent,
                pitch_semitones=settings.pitch_semitones,
            )
            # Wait briefly so live stream buffers smoothly, then cache audio via AudioCacheManager
            self._schedule_deferred_cache(
                song.id,
                token,
                stream=stream if audio_only else None,
            )
            self._notify_state()
        except MpvUnavailableError as exc:
            self._notify_error(str(exc))
        except Exception as exc:
            logger.exception("Playback worker failed")
            self._notify_error(f"Gagal memutar lagu: {exc}")

    def _prefetch_upcoming(self) -> None:
        upcoming = QueueManager.select_upcoming_prefetch_ids(
            self.queue.queue,
            self.queue.current_index,
            limit=1,
        )
        for vid in upcoming:
            self.youtube.ensure_cached_async(vid)

    def _handle_track_finished(self, reason: str = "eof") -> None:
        if reason == "error":
            song = self.queue.current_song
            if song and not song.is_local:
                with self._lock:
                    token = self._play_token
                    audio_only = self._active_audio_only
                threading.Thread(
                    target=self._fallback_cache_play_worker,
                    args=(song, token, audio_only),
                    daemon=True,
                ).start()
                return
            self._notify_error("Gagal memutar file audio.")
            self._notify_state()
            return
        if not self.config.settings.auto_next_enabled and self.queue.repeat_mode == RepeatMode.OFF:
            self._notify_state()
            return
        self.play_next(is_auto=True)

    def _fallback_cache_play_worker(
        self,
        song: Song,
        token: int,
        audio_only: bool = True,
    ) -> None:
        try:
            settings = self.config.settings
            resume_pos = self.engine.position_seconds if self.engine.position_seconds > 2.0 else 0.0

            if audio_only:
                cached = self.youtube.get_cached_file(song.id)
                if cached and cached.exists():
                    with self._lock:
                        if token != self._play_token:
                            return
                    self.engine.play_media(
                        source=str(cached),
                        audio_only=True,
                        start_seconds=resume_pos,
                        eq_enabled=settings.eq_enabled,
                        bands_db=settings.eq_bands,
                        volume_percent=settings.volume_percent,
                        pitch_semitones=settings.pitch_semitones,
                    )
                    self._notify_state()
                    return

            with self._lock:
                can_retry_live = token == self._play_token and token not in self._retried_tokens
                if can_retry_live:
                    self._retried_tokens.add(token)

            if can_retry_live:
                refreshed = self.youtube.resolve_stream(
                    song.id,
                    audio_only=audio_only,
                    force_refresh=True,
                )
                with self._lock:
                    if token != self._play_token:
                        return
                if refreshed is not None:
                    self.engine.play_media(
                        source=refreshed.url,
                        user_agent=refreshed.user_agent,
                        http_headers=refreshed.http_headers,
                        extra_audio_url=refreshed.extra_audio_url,
                        audio_only=audio_only,
                        start_seconds=resume_pos,
                        eq_enabled=settings.eq_enabled,
                        bands_db=settings.eq_bands,
                        volume_percent=settings.volume_percent,
                        pitch_semitones=settings.pitch_semitones,
                    )
                    self._schedule_deferred_cache(
                        song.id,
                        token,
                        stream=refreshed if audio_only else None,
                    )
                    self._notify_state()
                    return

            self._notify_error(f"Memuat cache lokal {song.title}...")
            cached = self.youtube._download_cache_blocking(song.id)
            with self._lock:
                if token != self._play_token:
                    return
            if cached and cached.exists():
                self.engine.play_media(
                    source=str(cached),
                    audio_only=True,
                    start_seconds=resume_pos,
                    eq_enabled=settings.eq_enabled,
                    bands_db=settings.eq_bands,
                    volume_percent=settings.volume_percent,
                    pitch_semitones=settings.pitch_semitones,
                )
                self._notify_state()
                return
            self._notify_error(f"Gagal memutar {song.title}.")
        except Exception as exc:
            self._notify_error(f"Gagal memutar {song.title}: {exc}")

    def toggle_play_pause(self) -> None:
        if self.queue.current_song is None and not getattr(self.engine, "has_media", False):
            return
        is_now_playing = self.engine.toggle_play_pause()
        self.announcer.announce("Diputar" if is_now_playing else "Dijeda")
        self._notify_state()

    def stop_playback(self) -> None:
        with self._lock:
            self._play_token += 1
            self._active_audio_only = True
            self._cancel_cache_timer()
        self.queue.clear_queue()
        self.engine.stop()
        self._notify_state()

    def play_next(self, is_auto: bool = False) -> None:
        nxt = self.queue.move_next(is_auto=is_auto)
        if nxt is not None:
            self._start_playback(nxt, announce=not is_auto)
        else:
            self._notify_state()

    def play_previous(self) -> None:
        if self.engine.position_seconds > 4.0:
            self.engine.seek_to(0.0)
            self.announcer.announce("Mulai ulang lagu")
            return
        prev = self.queue.move_previous()
        if prev is not None:
            self._start_playback(prev, announce=True)

    def seek_relative(self, delta_seconds: float) -> None:
        new_pos = self.engine.seek_relative(delta_seconds)
        direction = "Maju" if delta_seconds >= 0 else "Mundur"
        self.announcer.announce(f"{direction}, posisi {format_duration(new_pos)}")

    def announce_current_status(self) -> str:
        song = self.queue.current_song
        if song is None:
            msg = "Belum ada lagu yang diputar."
        else:
            dur = self.engine.duration_seconds or song.duration_seconds
            state = "Sedang diputar" if self.engine.is_playing else "Dijeda"
            msg = f"{state}: {song.title}, {song.artist}. Posisi {format_duration(self.engine.position_seconds)} dari {format_duration(dur)}"
        self.announcer.announce(msg)
        return msg

    # --- DSP Controls ---

    def _sync_dsp(self) -> None:
        s = self.config.settings
        self.config.save(s)
        self.engine.apply_dsp(
            eq_enabled=s.eq_enabled,
            bands_db=s.eq_bands,
            volume_percent=s.volume_percent,
            pitch_semitones=s.pitch_semitones,
        )
        self._notify_state()

    def set_eq_enabled(self, enabled: bool) -> None:
        self.config.settings.eq_enabled = enabled
        self._sync_dsp()
        self.announcer.announce("Equalizer aktif" if enabled else "Equalizer nonaktif")

    def select_eq_preset(self, preset_name: str) -> None:
        preset = next((p for p in DEFAULT_EQ_PRESETS if p.name == preset_name), None)
        if preset is None:
            return
        self.config.settings.eq_enabled = True
        self.config.settings.eq_preset = preset.name
        self.config.settings.eq_bands = list(preset.gains_db)
        self._sync_dsp()
        self.announcer.announce(f"Preset equalizer {preset.name}")

    def set_eq_band(self, index: int, level_db: int) -> None:
        if not (0 <= index < 5):
            return
        clamped = max(-12, min(12, int(level_db)))
        self.config.settings.eq_enabled = True
        self.config.settings.eq_bands[index] = clamped
        self.config.settings.eq_preset = "Kustom"
        self._sync_dsp()

    def set_volume_percent(self, percent: int) -> None:
        clamped = max(0, min(200, int(percent)))
        self.config.settings.volume_percent = clamped
        self._sync_dsp()
        if clamped == 0:
            self.announcer.announce("Volume 0 persen, suara dimatikan")
        else:
            self.announcer.announce(f"Volume {clamped} persen")

    def adjust_volume(self, delta: int) -> int:
        next_val = max(0, min(200, self.config.settings.volume_percent + delta))
        self.set_volume_percent(next_val)
        return next_val

    def set_pitch_semitones(self, semitones: float) -> None:
        snapped = round(max(-6.0, min(6.0, float(semitones))) * 2.0) / 2.0
        self.config.settings.pitch_semitones = snapped
        self._sync_dsp()
        self.announcer.announce(f"Nada {snapped:+.1f} semitone" if snapped != 0 else "Nada normal")

    def adjust_pitch(self, delta_semitones: float) -> float:
        next_val = self.config.settings.pitch_semitones + delta_semitones
        self.set_pitch_semitones(next_val)
        return self.config.settings.pitch_semitones

    def reset_dsp(self) -> None:
        self.config.settings.eq_enabled = False
        self.config.settings.eq_preset = "Normal"
        self.config.settings.eq_bands = [0, 0, 0, 0, 0]
        self.config.settings.volume_percent = 100
        self.config.settings.pitch_semitones = 0.0
        self._sync_dsp()
        self.announcer.announce("Volume 100 persen dan nada direset ke normal")

    def set_audio_only_mode(self, audio_only: bool) -> None:
        self.config.settings.audio_only_mode = bool(audio_only)
        self.config.save()
        self.engine.set_audio_only(audio_only)
        self.announcer.announce("Mode hanya audio" if audio_only else "Mode video")
        self._notify_state()

    def set_announce_actions(self, enabled: bool) -> None:
        self.config.settings.announce_actions = bool(enabled)
        self.config.save()
        self.announcer.enabled = bool(enabled)
        self._notify_state()

    def set_language(self, lang_code: str) -> str:
        from windows.core.i18n import normalize_language, tr

        normalized = normalize_language(lang_code)
        self.config.settings.language = normalized
        self.config.save()
        self.announcer.announce(tr(normalized, "lang_changed"))
        self._notify_state()
        return normalized

    def set_download_folder(self, folder: str) -> str:
        from pathlib import Path
        from windows.core.config import default_music_download_dir

        cleaned = (folder or "").strip() or str(default_music_download_dir())
        Path(cleaned).mkdir(parents=True, exist_ok=True)
        self.config.settings.download_folder = cleaned
        self.config.save()
        self.announcer.announce(f"Folder hasil unduhan diatur ke {cleaned}")
        self._notify_state()
        return cleaned

    def set_download_format(self, format_code: str) -> str:
        from windows.core.models import get_download_option

        opt = get_download_option(format_code)
        self.config.settings.download_format = opt.code
        self.config.save()
        self.announcer.announce(f"Format unduhan diatur ke {opt.label}")
        self._notify_state()
        return opt.code

    def get_preferred_download_option(self):
        from windows.core.models import get_download_option

        return get_download_option(self.config.settings.download_format)

    def set_audio_quality(self, quality_code: str) -> str:
        from windows.core.models import get_audio_quality_option

        opt = get_audio_quality_option(quality_code)
        self.config.settings.audio_quality = opt.code
        self.config.save()
        if hasattr(self.youtube, "preferred_audio_quality"):
            self.youtube.preferred_audio_quality = opt.code
        if hasattr(self.youtube, "clear_stream_cache"):
            self.youtube.clear_stream_cache()
        self.announcer.announce(f"Kualitas pemutaran audio diatur ke {opt.label}")
        self._notify_state()
        return opt.code

    def open_local_files(self, file_paths) -> List[Song]:
        from windows.services.local_music_scanner import song_from_local_file

        songs: List[Song] = []
        first_audio_only = True
        for idx, fp in enumerate(file_paths or []):
            try:
                song, is_audio = song_from_local_file(fp)
            except Exception:
                continue
            if idx == 0:
                first_audio_only = is_audio
            songs.append(song)
        if songs:
            self.play_queue(songs, start_index=0, audio_only=first_audio_only)
            self.announcer.announce(f"Memutar file komputer, {songs[0].title}")
        return songs

    def get_cache_stats(self) -> Tuple[int, int]:
        count, total_bytes = self.youtube.cache_manager.get_cache_stats()
        stems_dir = self.mvsep.stems_cache_dir
        if stems_dir.exists():
            for item in stems_dir.iterdir():
                if item.is_file():
                    count += 1
                    try:
                        total_bytes += item.stat().st_size
                    except OSError:
                        pass
        return (count, total_bytes)

    def clear_cache(self) -> Tuple[int, int]:
        deleted, freed = self.youtube.cache_manager.clear_cache()
        self.youtube.clear_stream_cache()
        stems_dir = self.mvsep.stems_cache_dir
        if stems_dir.exists():
            for item in list(stems_dir.iterdir()):
                if item.is_file():
                    try:
                        sz = item.stat().st_size
                        item.unlink()
                        deleted += 1
                        freed += sz
                    except OSError:
                        pass
        mb = freed / (1024 * 1024)
        if deleted > 0:
            self.announcer.announce(f"Cache dibersihkan, {deleted} file dihapus, {mb:.1f} megabyte dibebaskan")
        else:
            self.announcer.announce("Cache sudah kosong")
        self._notify_state()
        return (deleted, freed)

    def preview_local_stem(self, file_path: str, label: str) -> None:
        settings = self.config.settings
        try:
            self.engine.play_media(
                source=file_path,
                audio_only=True,
                eq_enabled=settings.eq_enabled,
                bands_db=settings.eq_bands,
                volume_percent=settings.volume_percent,
                pitch_semitones=settings.pitch_semitones,
            )
            self.announcer.announce(f"Memutar pratinjau {label}")
            self._notify_state()
        except Exception as exc:
            self._notify_error(f"Gagal memutar stem: {exc}")

    def shutdown(self) -> None:
        with self._lock:
            self._play_token += 1
            self._cancel_cache_timer()
        self.engine.shutdown()
        self.youtube.shutdown()
        self.storage.close()
