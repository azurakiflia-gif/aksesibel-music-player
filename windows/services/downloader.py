from __future__ import annotations

import logging
import re
import shutil
import subprocess
from pathlib import Path
from typing import Callable, Optional

import yt_dlp

from windows.core.config import ConfigStore, default_music_download_dir
from windows.core.models import DownloadOption, Song
from windows.core.storage import LocalStorage
from windows.services.youtube_service import YouTubeService

logger = logging.getLogger("kiffly.downloader")


def sanitize_filename(name: str, max_len: int = 90) -> str:
    cleaned = re.sub(r'[\\/:*?"<>|\r\n]+', " ", (name or "Lagu")).strip()
    cleaned = re.sub(r"\s+", " ", cleaned)
    if not cleaned:
        cleaned = "Lagu"
    return cleaned[:max_len].strip()


def find_ffmpeg_executable() -> Optional[str]:
    found = shutil.which("ffmpeg")
    if found:
        return found
    try:
        import static_ffmpeg

        static_ffmpeg.add_paths()
        return shutil.which("ffmpeg")
    except Exception:
        return None


class DownloadService:
    """Downloads YouTube tracks as MP3 (128/192/320 kbps), M4A, or MP4 Video into Windows Music folder."""

    def __init__(
        self,
        config_store: ConfigStore,
        storage: LocalStorage,
        youtube: YouTubeService,
    ) -> None:
        self.config = config_store
        self.storage = storage
        self.youtube = youtube

    def get_download_root(self, is_video: bool = False) -> Path:
        base = Path(self.config.settings.download_folder or str(default_music_download_dir()))
        target = base / "Video" if is_video else base
        target.mkdir(parents=True, exist_ok=True)
        return target

    def download_song(
        self,
        song: Song,
        option: DownloadOption,
        on_progress: Optional[Callable[[int, str], None]] = None,
    ) -> Path:
        if not song.id or song.id.startswith("local_"):
            raise ValueError("Hanya lagu YouTube yang dapat diunduh.")

        out_dir = self.get_download_root(is_video=option.is_video)
        safe_title = sanitize_filename(song.title)
        safe_artist = sanitize_filename(song.artist, max_len=40)
        base_name = f"{safe_title} - {safe_artist}" if safe_artist else safe_title
        final_path = out_dir / f"{base_name}.{option.ext}"

        if on_progress:
            on_progress(5, f"Menyiapkan unduhan {option.label}...")

        # Fast-path using cached audio file when downloading audio
        cached_file = None if option.is_video else self.youtube.get_cached_file(song.id)
        ffmpeg_exe = find_ffmpeg_executable()

        if cached_file is not None and cached_file.exists():
            if option.ext == "m4a" and cached_file.suffix.lower() == ".m4a":
                shutil.copy2(cached_file, final_path)
                if on_progress:
                    on_progress(100, "Selesai (dari cache)")
                self.storage.record_download(
                    song=song,
                    local_file_path=str(final_path),
                    format_label=option.label,
                    file_size_bytes=final_path.stat().st_size,
                )
                return final_path

            if option.ext == "mp3" and ffmpeg_exe:
                if on_progress:
                    on_progress(45, f"Mengonversi audio ke MP3 {option.bitrate_kbps} kbps...")
                tmp_mp3 = out_dir / f"{base_name}.part.mp3"
                cmd = [
                    ffmpeg_exe,
                    "-y",
                    "-i",
                    str(cached_file),
                    "-vn",
                    "-c:a",
                    "libmp3lame",
                    "-b:a",
                    f"{option.bitrate_kbps}k",
                    str(tmp_mp3),
                ]
                proc = subprocess.run(cmd, capture_output=True, text=True)
                if proc.returncode == 0 and tmp_mp3.exists() and tmp_mp3.stat().st_size > 1024:
                    if final_path.exists():
                        final_path.unlink()
                    tmp_mp3.rename(final_path)
                    if on_progress:
                        on_progress(100, "Unduhan selesai")
                    self.storage.record_download(
                        song=song,
                        local_file_path=str(final_path),
                        format_label=option.label,
                        file_size_bytes=final_path.stat().st_size,
                    )
                    return final_path
                tmp_mp3.unlink(missing_ok=True)

        # Download via yt-dlp
        def _hook(d: dict) -> None:
            if not on_progress:
                return
            st = d.get("status")
            if st == "downloading":
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                dl = d.get("downloaded_bytes") or 0
                pct = int((dl / total) * 85) if total > 0 else 25
                mb_dl = dl / (1024 * 1024)
                mb_tot = total / (1024 * 1024)
                msg = (
                    f"Mengunduh {pct}% ({mb_dl:.1f}/{mb_tot:.1f} MB)"
                    if total > 0
                    else f"Mengunduh ({mb_dl:.1f} MB)..."
                )
                on_progress(max(5, min(88, pct)), msg)
            elif st == "finished":
                on_progress(90, "Menyelesaikan format file...")

        out_template = str(out_dir / f"{base_name}.%(ext)s")
        ydl_opts: dict = {
            "quiet": True,
            "no_warnings": True,
            "noplaylist": True,
            "outtmpl": out_template,
            "progress_hooks": [_hook],
        }
        if ffmpeg_exe:
            ydl_opts["ffmpeg_location"] = str(Path(ffmpeg_exe).parent)

        if option.is_video:
            ydl_opts["format"] = "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best"
            ydl_opts["merge_output_format"] = "mp4"
        elif option.ext == "mp3":
            if not ffmpeg_exe:
                raise RuntimeError("FFmpeg tidak ditemukan untuk konversi MP3.")
            ydl_opts["format"] = "bestaudio/best"
            ydl_opts["postprocessors"] = [
                {
                    "key": "FFmpegExtractAudio",
                    "preferredcodec": "mp3",
                    "preferredquality": str(option.bitrate_kbps),
                }
            ]
        else:
            ydl_opts["format"] = "bestaudio[ext=m4a]/bestaudio/best"

        with yt_dlp.YoutubeDL(ydl_opts) as ydl:
            ydl.download([f"https://www.youtube.com/watch?v={song.id}"])

        resolved_path = final_path
        if not resolved_path.exists():
            matches = sorted(
                out_dir.glob(f"{base_name}.*"),
                key=lambda p: p.stat().st_mtime,
                reverse=True,
            )
            if matches:
                resolved_path = matches[0]

        if not resolved_path.exists() or resolved_path.stat().st_size <= 1024:
            raise RuntimeError("File hasil unduhan tidak ditemukan atau kosong.")

        self.storage.record_download(
            song=song,
            local_file_path=str(resolved_path),
            format_label=option.label,
            file_size_bytes=resolved_path.stat().st_size,
        )
        if on_progress:
            on_progress(100, "Unduhan selesai")
        return resolved_path
