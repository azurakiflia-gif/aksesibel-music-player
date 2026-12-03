import shutil
import uuid
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, File, Form, HTTPException, UploadFile
from fastapi.responses import FileResponse

from ..services.separator_service import detect_engines, separator_service

router = APIRouter(prefix="/api/separate", tags=["ai-separation"])


@router.get("/engines")
async def get_available_engines():
    return {
        "success": True,
        "engines": detect_engines(),
    }


@router.post("")
async def start_separation(
    file: Optional[UploadFile] = File(default=None),
    videoId: str = Form(default=""),
    engine: str = Form(default="auto"),
    mode: str = Form(default="2stems"),
    title: str = Form(default="Lagu"),
):
    if file is None and not videoId.strip():
        raise HTTPException(status_code=400, detail="Kirim file audio atau videoId untuk dipisahkan.")

    caps = detect_engines()
    if not caps["ready"]:
        raise HTTPException(
            status_code=503,
            detail="Engine AI (demucs / audio-separator MDX-Net) belum terpasang di server ini.",
        )

    temp_job_dir: Optional[Path] = None
    saved_upload_path: Optional[Path] = None

    if file is not None and file.filename:
        temp_id = uuid.uuid4().hex[:12]
        temp_job_dir = separator_service.stems_root / temp_id
        temp_job_dir.mkdir(parents=True, exist_ok=True)
        suffix = Path(file.filename).suffix or ".mp3"
        saved_upload_path = temp_job_dir / f"upload_source{suffix}"
        with saved_upload_path.open("wb") as out_f:
            shutil.copyfileobj(file.file, out_f)
        if not title or title == "Lagu":
            title = Path(file.filename).stem

    try:
        job = separator_service.submit_job(
            title=title,
            engine=engine,
            mode=mode,
            video_id=videoId,
            uploaded_path=saved_upload_path,
            work_dir=temp_job_dir,
        )
    except Exception as exc:
        if temp_job_dir and temp_job_dir.exists():
            shutil.rmtree(temp_job_dir, ignore_errors=True)
        raise HTTPException(status_code=400, detail=str(exc))

    return {
        "success": True,
        "jobId": job.job_id,
        "status": job.status,
        "engineUsed": job.engine_used,
        "job": job.to_dict(),
    }


@router.get("/status/{job_id}")
async def get_separation_status(job_id: str):
    job = separator_service.get_job(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Job pemisahan tidak ditemukan")
    return {
        "success": True,
        "job": job.to_dict(),
    }


@router.get("/files/{job_id}/{filename}")
@router.head("/files/{job_id}/{filename}")
async def download_stem_file(job_id: str, filename: str):
    filepath = separator_service.get_stem_file(job_id, filename)
    if not filepath:
        raise HTTPException(status_code=404, detail="File stem tidak ditemukan")
    return FileResponse(
        path=str(filepath),
        filename=filename,
        media_type="audio/mpeg" if filename.lower().endswith(".mp3") else "application/octet-stream",
    )
