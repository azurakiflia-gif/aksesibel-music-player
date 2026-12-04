import importlib.util
import logging
import os
import re
import shutil
import subprocess
import sys
import time
import uuid
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Dict, List, Optional

from yt_dlp import YoutubeDL

from ..config import settings

logger = logging.getLogger("kiffly.separator")

STEM_LABELS_ID = {
    "vocals": "Vokal Saja (Acapella)",
    "instrumental": "Musik Saja (Karaoke)",
    "no_vocals": "Musik Saja (Karaoke)",
    "drums": "Drum",
    "bass": "Bass",
    "other": "Instrumen Lain",
}


def _safe_name(text: str, max_len: int = 48) -> str:
    cleaned = re.sub(r'[\\/*?:"<>|]+', "", text or "audio").strip()
    cleaned = re.sub(r"\s+", "_", cleaned)
    return (cleaned[:max_len].strip("_") or "audio")


def detect_engines() -> Dict[str, Any]:
    has_mdx = importlib.util.find_spec("audio_separator") is not None
    has_demucs = importlib.util.find_spec("demucs") is not None or shutil.which("demucs") is not None
    has_ffmpeg = shutil.which("ffmpeg") is not None

    device = "cpu"
    if importlib.util.find_spec("torch") is not None:
        try:
            import torch
            if torch.cuda.is_available():
                device = "cuda"
        except Exception:
            pass

    recommended = "mdx" if has_mdx else ("demucs" if has_demucs else "none")
    return {
        "mdx": has_mdx,
        "demucs": has_demucs,
        "ffmpeg": has_ffmpeg,
        "device": device,
        "recommendedEngine": recommended,
        "ready": (has_mdx or has_demucs),
    }


@dataclass
class StemResult:
    id: str
    label: str
    filename: str
    size_bytes: int
    url: str

    def to_dict(self) -> Dict[str, Any]:
        return {
            "id": self.id,
            "label": self.label,
            "filename": self.filename,
            "sizeBytes": self.size_bytes,
            "url": self.url,
        }


@dataclass
class SeparationJob:
    job_id: str
    title: str
    engine_requested: str
    engine_used: str = ""
    mode: str = "2stems"
    video_id: str = ""
    source_path: Optional[Path] = None
    work_dir: Path = field(default_factory=Path)
    status: str = "queued"  # queued | downloading | separating | converting | completed | failed
    progress: float = 0.0
    step: str = "Menunggu antrean..."
    error: Optional[str] = None
    stems: List[StemResult] = field(default_factory=list)
    created_at: float = field(default_factory=time.time)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "jobId": self.job_id,
            "title": self.title,
            "engineRequested": self.engine_requested,
            "engineUsed": self.engine_used,
            "mode": self.mode,
            "status": self.status,
            "progress": round(self.progress, 1),
            "step": self.step,
            "error": self.error,
            "stems": [s.to_dict() for s in self.stems],
            "createdAt": self.created_at,
        }


class SeparatorService:
    def __init__(self) -> None:
        self.stems_root = settings.download_dir / "stems"
        self.stems_root.mkdir(parents=True, exist_ok=True)
        self.model_cache_dir = Path(
            os.getenv("KIFFLY_MODEL_CACHE", str(settings.download_dir / "ai_models"))
        )
        self.model_cache_dir.mkdir(parents=True, exist_ok=True)
        self.jobs: Dict[str, SeparationJob] = {}
        # Di server 16 GB RAM (mis. Hugging Face CPU Basic), 2 worker aman untuk MDX-Net/Demucs tanpa antrean 1-per-1
        workers = max(1, min(4, int(os.getenv("SEPARATOR_MAX_WORKERS", "2"))))
        self.executor = ThreadPoolExecutor(max_workers=workers)

    def _cleanup_expired_jobs(self, max_age_sec: int = 7200) -> None:
        now = time.time()
        expired = [jid for jid, job in self.jobs.items() if (now - job.created_at) > max_age_sec]
        for jid in expired:
            job = self.jobs.pop(jid, None)
            if job and job.work_dir.exists():
                shutil.rmtree(job.work_dir, ignore_errors=True)

    def _resolve_engine(self, requested: str, mode: str) -> str:
        caps = detect_engines()
        has_mdx = caps["mdx"]
        has_demucs = caps["demucs"]

        if not has_mdx and not has_demucs:
            raise RuntimeError(
                "Engine AI (demucs / audio-separator MDX-Net) belum terpasang di server."
            )

        req = (requested or "auto").lower().strip()
        if req == "demucs":
            if has_demucs:
                return "demucs"
            raise RuntimeError("Engine Demucs belum terpasang di server.")
        if req == "mdx":
            if has_mdx:
                return "mdx"
            raise RuntimeError("Engine MDX-Net (audio-separator) belum terpasang di server.")

        # Auto selection
        if mode == "4stems" and has_demucs:
            return "demucs"
        return "mdx" if has_mdx else "demucs"

    def submit_job(
        self,
        title: str,
        engine: str = "auto",
        mode: str = "2stems",
        video_id: str = "",
        uploaded_path: Optional[Path] = None,
        work_dir: Optional[Path] = None,
    ) -> SeparationJob:
        self._cleanup_expired_jobs()
        normalized_mode = "4stems" if mode == "4stems" else "2stems"
        engine_used = self._resolve_engine(engine, normalized_mode)

        job_id = uuid.uuid4().hex[:12]
        job_dir = work_dir or (self.stems_root / job_id)
        job_dir.mkdir(parents=True, exist_ok=True)

        job = SeparationJob(
            job_id=job_id,
            title=title or "Lagu",
            engine_requested=engine,
            engine_used=engine_used,
            mode=normalized_mode,
            video_id=video_id.strip(),
            source_path=uploaded_path,
            work_dir=job_dir,
            status="queued",
            progress=5.0,
            step="Menyiapkan pemisahan audio AI...",
        )
        self.jobs[job_id] = job
        self.executor.submit(self._run_job, job)
        return job

    def get_job(self, job_id: str) -> Optional[SeparationJob]:
        return self.jobs.get(job_id)

    def get_stem_file(self, job_id: str, filename: str) -> Optional[Path]:
        if "/" in filename or "\\" in filename or ".." in filename:
            return None
        path = self.stems_root / job_id / filename
        if path.exists() and path.is_file():
            return path
        return None

    def _run_job(self, job: SeparationJob) -> None:
        try:
            input_path = job.source_path
            if input_path is None or not input_path.exists():
                if not job.video_id:
                    raise ValueError("Tidak ada file audio atau videoId untuk diproses.")
                job.status = "downloading"
                job.progress = 15.0
                job.step = "Mengunduh audio dari YouTube di server..."
                input_path = self._download_youtube_audio(job.video_id, job.work_dir)

            prepared_wav = job.work_dir / "source_input.wav"
            if shutil.which("ffmpeg"):
                job.step = "Menyiapkan format audio standar..."
                job.progress = 25.0
                subprocess.run(
                    [
                        "ffmpeg", "-y", "-i", str(input_path),
                        "-vn", "-acodec", "pcm_s16le", "-ar", "44100", "-ac", "2",
                        str(prepared_wav),
                    ],
                    check=True,
                    stdout=subprocess.PIPE,
                    stderr=subprocess.PIPE,
                )
                audio_for_ai = prepared_wav
            else:
                audio_for_ai = input_path

            job.status = "separating"
            job.progress = 40.0
            raw_out_dir = job.work_dir / "raw"
            raw_out_dir.mkdir(parents=True, exist_ok=True)

            if job.engine_used == "mdx":
                job.step = "Memisahkan vokal & musik dengan MDX-Net..."
                stem_files = self._run_mdx(audio_for_ai, raw_out_dir)
            else:
                job.step = "Memisahkan trek musik dengan Demucs..."
                stem_files = self._run_demucs(audio_for_ai, raw_out_dir, job.mode)

            if not stem_files:
                raise RuntimeError("Tidak ada file stem yang dihasilkan oleh engine AI.")

            job.status = "converting"
            job.progress = 85.0
            job.step = "Mengonversi hasil stem ke MP3..."

            base_prefix = _safe_name(job.title)
            has_ffmpeg = shutil.which("ffmpeg") is not None
            final_stems: List[StemResult] = []

            for stem_key, src_file in stem_files.items():
                if not src_file.exists():
                    continue
                target_ext = ".mp3" if has_ffmpeg else src_file.suffix
                out_filename = f"{base_prefix}_{stem_key}{target_ext}"
                out_path = job.work_dir / out_filename

                if has_ffmpeg:
                    subprocess.run(
                        [
                            "ffmpeg", "-y", "-i", str(src_file),
                            "-vn", "-codec:a", "libmp3lame", "-b:a", "192k",
                            str(out_path),
                        ],
                        check=True,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.PIPE,
                    )
                else:
                    shutil.copy2(src_file, out_path)

                label = STEM_LABELS_ID.get(stem_key, stem_key.capitalize())
                final_stems.append(
                    StemResult(
                        id=stem_key,
                        label=label,
                        filename=out_filename,
                        size_bytes=out_path.stat().st_size,
                        url=f"/api/separate/files/{job.job_id}/{out_filename}",
                    )
                )

            # Cleanup heavy intermediate & uploaded source files to preserve free server disk space
            shutil.rmtree(raw_out_dir, ignore_errors=True)
            if prepared_wav.exists():
                prepared_wav.unlink(missing_ok=True)
            if job.source_path and job.source_path.exists():
                job.source_path.unlink(missing_ok=True)

            job.stems = final_stems
            job.status = "completed"
            job.progress = 100.0
            job.step = "Pemisahan audio selesai!"
        except Exception as exc:
            logger.exception("Separation job %s failed", job.job_id)
            job.status = "failed"
            job.progress = 0.0
            job.step = "Gagal memproses pemisahan audio"
            job.error = str(exc)

    def _download_youtube_audio(self, video_id: str, target_dir: Path) -> Path:
        url = f"https://www.youtube.com/watch?v={video_id}" if not video_id.startswith("http") else video_id
        out_tmpl = str(target_dir / "yt_source.%(ext)s")
        ydl_opts = {
            "format": "bestaudio/best",
            "outtmpl": out_tmpl,
            "quiet": True,
            "no_warnings": True,
            "extractor_args": {
                "youtube": {
                    "player_client": ["android", "web", "mweb"]
                }
            },
        }
        with YoutubeDL(ydl_opts) as ydl:
            info = ydl.extract_info(url, download=True)
            ext = (info or {}).get("ext") or "m4a"
            candidate = target_dir / f"yt_source.{ext}"
            if candidate.exists():
                return candidate
        for f in target_dir.glob("yt_source.*"):
            return f
        raise FileNotFoundError("Gagal mengunduh sumber audio YouTube.")

    def _run_mdx(self, input_audio: Path, raw_out_dir: Path) -> Dict[str, Path]:
        from audio_separator.separator import Separator

        model_name = os.getenv("MDX_MODEL", "UVR-MDX-NET-Inst_HQ_3.onnx")
        sep = Separator(
            output_dir=str(raw_out_dir),
            output_format="WAV",
            model_file_dir=str(self.model_cache_dir),
        )
        sep.load_model(model_filename=model_name)
        produced = sep.separate(str(input_audio))

        stems: Dict[str, Path] = {}
        for item in produced:
            p = Path(item)
            if not p.is_absolute():
                p = raw_out_dir / p.name
            lower = p.name.lower()
            if "vocal" in lower and "no_vocal" not in lower:
                stems["vocals"] = p
            elif "instrumental" in lower or "no_vocal" in lower or "inst" in lower:
                stems["instrumental"] = p
            else:
                stems[p.stem] = p
        return stems

    def _run_demucs(self, input_audio: Path, raw_out_dir: Path, mode: str) -> Dict[str, Path]:
        model_name = os.getenv("DEMUCS_MODEL", "htdemucs")
        cmd = [
            sys.executable, "-m", "demucs.separate",
            "-n", model_name,
            "-d", "cpu",
            "--out", str(raw_out_dir),
        ]
        if mode != "4stems":
            cmd.append("--two-stems=vocals")
        cmd.append(str(input_audio))

        proc = subprocess.run(cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
        if proc.returncode != 0:
            raise RuntimeError(proc.stderr.strip() or proc.stdout.strip() or "Demucs gagal dijalankan")

        stems: Dict[str, Path] = {}
        for wav in raw_out_dir.rglob("*.wav"):
            key = wav.stem.lower()
            if key == "no_vocals":
                stems["instrumental"] = wav
            else:
                stems[key] = wav
        return stems


separator_service = SeparatorService()
