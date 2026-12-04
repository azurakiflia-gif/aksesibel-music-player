import os
import sys
from pathlib import Path
from pydantic import BaseModel

BASE_DIR = Path(__file__).resolve().parent.parent

# User-provided yt-dlp source integration (C:\Users\Zulkifli\Downloads\KFL MUSIK\yt-dlp-master\yt-dlp-master)
ytdlp_candidates = [
    Path(r"C:\Users\Zulkifli\Downloads\KFL MUSIK\yt-dlp-master\yt-dlp-master"),
    Path(os.getenv("YTDLP_DIR", "")),
    BASE_DIR.parent / "yt-dlp-master" / "yt-dlp-master",
    BASE_DIR.parent / "yt-dlp-master",
]
resolved_ytdlp_source = ""
for ytdlp_path in ytdlp_candidates:
    if ytdlp_path and ytdlp_path.exists() and (ytdlp_path / "yt_dlp").exists():
        ytdlp_str = str(ytdlp_path.resolve())
        if ytdlp_str not in sys.path:
            sys.path.insert(0, ytdlp_str)
        resolved_ytdlp_source = ytdlp_str
        break

# Auto-add FFmpeg and Deno (JS runtime for yt-dlp) from WinGet packages if present
ffmpeg_candidates = [
    Path(os.environ.get("LOCALAPPDATA", "")) / "Microsoft" / "WinGet" / "Packages",
    Path("C:/Program Files/ffmpeg/bin"),
]
for base in ffmpeg_candidates:
    if base.exists():
        for p in base.glob("**/ffmpeg.exe"):
            ffmpeg_dir = str(p.parent)
            if ffmpeg_dir not in os.environ.get("PATH", ""):
                os.environ["PATH"] = ffmpeg_dir + os.pathsep + os.environ.get("PATH", "")
            break
        for p in base.glob("**/deno.exe"):
            deno_dir = str(p.parent)
            if deno_dir not in os.environ.get("PATH", ""):
                os.environ["PATH"] = deno_dir + os.pathsep + os.environ.get("PATH", "")
            break

_raw_download_dir = os.getenv("DOWNLOAD_DIR", "downloads")
_resolved_download_dir = (
    Path(_raw_download_dir)
    if Path(_raw_download_dir).is_absolute()
    else (BASE_DIR / _raw_download_dir)
)

class Settings(BaseModel):
    youtube_api_key: str = os.getenv("YOUTUBE_API_KEY", "")
    host: str = os.getenv("HOST", "0.0.0.0")
    port: int = int(os.getenv("PORT", "8000"))
    download_dir: Path = _resolved_download_dir
    max_download_size_mb: int = int(os.getenv("MAX_DOWNLOAD_SIZE_MB", "250"))
    allowed_origins: list[str] = ["*"]
    ytdlp_source: str = resolved_ytdlp_source

settings = Settings()
settings.download_dir.mkdir(parents=True, exist_ok=True)

