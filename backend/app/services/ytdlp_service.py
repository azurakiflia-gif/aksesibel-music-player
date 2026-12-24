import os
import re
import logging
from pathlib import Path
from typing import Dict, Any, Optional, Callable
from yt_dlp import YoutubeDL
from yt_dlp.utils import DownloadCancelled
from ..config import settings
from .youtube_service import format_duration

logger = logging.getLogger("kiffly.ytdlp")

def sanitize_filename(name: str) -> str:
    return re.sub(r'[\\/*?:"<>|]', "", name).strip()

def format_bytes(b: Optional[float]) -> str:
    if not b or b <= 0:
        return "0 MB"
    mb = b / (1024 * 1024)
    if mb >= 1024:
        return f"{mb / 1024:.2f} GB"
    return f"{mb:.1f} MB"

def format_speed(bps: Optional[float]) -> str:
    if not bps or bps <= 0:
        return "0 KB/s"
    kbps = bps / 1024
    if kbps >= 1024:
        return f"{kbps / 1024:.1f} MB/s"
    return f"{kbps:.0f} KB/s"

def format_eta(seconds: Optional[int]) -> str:
    if not seconds or seconds <= 0:
        return "--:--"
    m, s = divmod(int(seconds), 60)
    h, m = divmod(m, 60)
    if h > 0:
        return f"{h:02d}:{m:02d}:{s:02d}"
    return f"{m:02d}:{s:02d}"

class YtDlpService:
    def get_info(self, video_id: str) -> Dict[str, Any]:
        url = f"https://www.youtube.com/watch?v={video_id}" if not video_id.startswith("http") else video_id
        ydl_opts = {
            "quiet": True,
            "no_warnings": True,
            "skip_download": True,
            "extractor_args": {
                "youtube": {
                    "player_client": ["android", "web", "mweb"]
                }
            }
        }
        with YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(url, download=False)
            if not info:
                raise ValueError("Could not retrieve media information")

            dur_sec = info.get("duration", 0) or 0
            formats = info.get("formats", [])

            # Dynamic resolutions
            res_set = set()
            for f in formats:
                h = f.get("height")
                vcodec = f.get("vcodec", "none")
                if h and vcodec != "none" and h >= 144:
                    res_set.add(h)
            sorted_res = [f"{h}p" for h in sorted(res_set, reverse=True)] or ["1080p", "720p", "480p", "360p"]

            # Estimate approximate size for audio
            approx_size_bytes = int(dur_sec * (192 * 1024 / 8)) if dur_sec else 5 * 1024 * 1024

            return {
                "id": info.get("id", video_id),
                "title": info.get("title", "Unknown Title"),
                "artist": info.get("uploader") or info.get("channel") or "Unknown Artist",
                "thumbnailUrl": info.get("thumbnail") or f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg",
                "duration": format_duration(int(dur_sec)),
                "durationSeconds": int(dur_sec),
                "viewCount": info.get("view_count", 0),
                "audio": {
                    "format": "mp3",
                    "quality": "192 kbps",
                    "approxSize": format_bytes(approx_size_bytes),
                    "approxSizeBytes": approx_size_bytes
                },
                "videoResolutions": sorted_res
            }

    def get_stream_info(self, video_id: str) -> Dict[str, Any]:
        url = f"https://www.youtube.com/watch?v={video_id}" if not video_id.startswith("http") else video_id
        ydl_opts = {
            "quiet": True,
            "no_warnings": True,
            "skip_download": True,
            "format": "bestaudio/best",
        }
        with YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(url, download=False)
            stream_url = info.get("url")
            dur_sec = info.get("duration", 0) or 0
            return {
                "id": info.get("id", video_id),
                "title": info.get("title", "Unknown Title"),
                "artist": info.get("uploader") or info.get("channel") or "Unknown Artist",
                "thumbnailUrl": info.get("thumbnail") or f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg",
                "duration": format_duration(int(dur_sec)),
                "durationSeconds": int(dur_sec),
                "streamUrl": stream_url
            }

    def download_media(
        self,
        task_id: str,
        video_id: str,
        media_type: str,
        quality: str,
        requested_format: Optional[str] = None,
        progress_callback: Optional[Callable[[Dict[str, Any]], None]] = None,
        cancel_checker: Optional[Callable[[], bool]] = None
    ) -> Dict[str, Any]:
        url = f"https://www.youtube.com/watch?v={video_id}" if not video_id.startswith("http") else video_id
        out_tmpl = str(settings.download_dir / f"{task_id}_%(title).100s.%(ext)s")

        def hook(d):
            if cancel_checker and cancel_checker():
                raise DownloadCancelled("Download cancelled by user")

            status = d.get("status")
            if status == "downloading" and progress_callback:
                total = d.get("total_bytes") or d.get("total_bytes_estimate") or 0
                downloaded = d.get("downloaded_bytes", 0)
                percent = (downloaded / total * 100) if total > 0 else 0.0
                speed = d.get("speed")
                eta = d.get("eta")

                progress_callback({
                    "status": "DOWNLOADING",
                    "percent": round(percent, 1),
                    "downloadedFormatted": format_bytes(downloaded),
                    "totalFormatted": format_bytes(total) if total > 0 else "...",
                    "speedFormatted": format_speed(speed),
                    "etaFormatted": format_eta(eta),
                    "downloadedBytes": downloaded,
                    "totalBytes": total,
                })
            elif status == "finished" and progress_callback:
                progress_callback({
                    "status": "CONVERTING",
                    "percent": 99.0,
                    "downloadedFormatted": "Selesai Mengunduh",
                    "totalFormatted": "",
                    "speedFormatted": "Memproses audio/video...",
                    "etaFormatted": "--:--"
                })

        ydl_opts = {
            "outtmpl": out_tmpl,
            "progress_hooks": [hook],
            "quiet": True,
            "no_warnings": True,
            "nocheckcertificate": True,
            "ignoreerrors": False,
            "retries": 10,
            "fragment_retries": 10,
            "file_access_retries": 5,
            "socket_timeout": 30,
            "extractor_retries": 5,
            "extractor_args": {
                "youtube": {
                    "player_client": ["android", "web", "mweb"]
                }
            }
        }

        if media_type == "audio":
            codec = requested_format or "mp3"
            bitrate_match = re.search(r"(\d+)", quality)
            bitrate = bitrate_match.group(1) if bitrate_match else "192"

            ydl_opts.update({
                "format": "bestaudio/best",
                "postprocessors": [
                    {
                        "key": "FFmpegExtractAudio",
                        "preferredcodec": codec,
                        "preferredquality": bitrate,
                    },
                    {"key": "FFmpegMetadata"},
                    {"key": "EmbedThumbnail", "already_have_thumbnail": False}
                ],
                "writethumbnail": True,
            })
        else:
            # Video
            height_match = re.search(r"(\d+)", quality)
            target_h = int(height_match.group(1)) if height_match else 720
            ydl_opts.update({
                "format": f"bestvideo[height<={target_h}]+bestaudio/best[height<={target_h}]/best",
                "merge_output_format": requested_format or "mp4",
                "postprocessors": [
                    {"key": "FFmpegMetadata"}
                ]
            })

        with YoutubeDL(ydl_opts) as ydl:
            meta = ydl.extract_info(url, download=True)
            if not meta:
                raise ValueError("Could not extract info during download")

            expected_ext = (requested_format or "mp3") if media_type == "audio" else (requested_format or "mp4")
            downloaded_files = list(settings.download_dir.glob(f"{task_id}_*"))
            final_file = None
            for f in downloaded_files:
                if f.suffix.lower() == f".{expected_ext.lower()}":
                    final_file = f
                    break
            if not final_file and downloaded_files:
                final_file = downloaded_files[0]

            if not final_file or not final_file.exists():
                raise FileNotFoundError("Output file was not found after yt-dlp execution")

            dur_sec = meta.get("duration", 0) or 0
            size = final_file.stat().st_size

            return {
                "filename": final_file.name,
                "filepath": str(final_file.resolve()),
                "filesize": size,
                "filesizeFormatted": format_bytes(size),
                "mediaType": media_type,
                "format": expected_ext,
                "title": meta.get("title", "Unknown Title"),
                "artist": meta.get("uploader") or meta.get("channel") or "Unknown Artist",
                "duration": format_duration(int(dur_sec)),
                "durationSeconds": int(dur_sec),
                "thumbnailUrl": meta.get("thumbnail") or f"https://i.ytimg.com/vi/{video_id}/hqdefault.jpg"
            }

ytdlp_service = YtDlpService()
