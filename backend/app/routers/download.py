import os
from pathlib import Path
from pydantic import BaseModel
from fastapi import APIRouter, HTTPException, BackgroundTasks
from fastapi.responses import FileResponse
from ..config import settings
from ..services.task_manager import task_manager

router = APIRouter(prefix="/api", tags=["download"])

class DownloadRequest(BaseModel):
    videoId: str
    mediaType: str = "audio"
    quality: str = "192 kbps"
    title: str = ""
    artist: str = ""
    thumbnailUrl: str = ""

@router.post("/download")
async def start_download(req: DownloadRequest):
    if not req.videoId:
        raise HTTPException(status_code=400, detail="videoId is required")
    task = task_manager.add_task(
        video_id=req.videoId,
        media_type=req.mediaType,
        quality=req.quality,
        title=req.title,
        artist=req.artist,
        thumbnail_url=req.thumbnailUrl
    )
    return {
        "success": True,
        "taskId": task.task_id,
        "status": task.status,
        "task": task.to_dict()
    }

@router.get("/tasks")
async def list_tasks():
    return {
        "success": True,
        "tasks": task_manager.list_tasks()
    }

@router.get("/tasks/{task_id}")
async def get_task_status(task_id: str):
    task = task_manager.get_task(task_id)
    if not task:
        raise HTTPException(status_code=404, detail="Task not found")
    return {
        "success": True,
        "task": task.to_dict()
    }

@router.post("/tasks/{task_id}/cancel")
async def cancel_task(task_id: str):
    success = task_manager.cancel_task(task_id)
    return {
        "success": success,
        "message": "Task cancelled" if success else "Cannot cancel task"
    }

@router.get("/files/{filename}")
@router.head("/files/{filename}")
async def download_file(filename: str):
    filepath = settings.download_dir / filename
    if not filepath.exists() or not filepath.is_file():
        raise HTTPException(status_code=404, detail="File not found")
    return FileResponse(
        path=str(filepath),
        filename=filename,
        media_type="application/octet-stream"
    )
