import time
import uuid
import logging
from concurrent.futures import ThreadPoolExecutor
from typing import Dict, Any, Optional
from .ytdlp_service import ytdlp_service

logger = logging.getLogger("kiffly.tasks")

class Task:
    def __init__(self, task_id: str, video_id: str, media_type: str, quality: str, title: str = "", artist: str = "", thumbnail_url: str = ""):
        self.task_id = task_id
        self.video_id = video_id
        self.media_type = media_type
        self.quality = quality
        self.title = title
        self.artist = artist
        self.thumbnail_url = thumbnail_url
        self.status = "QUEUED"
        self.percent = 0.0
        self.downloaded_formatted = "0 MB"
        self.total_formatted = ""
        self.speed_formatted = ""
        self.eta_formatted = "--:--"
        self.error_message: Optional[str] = None
        self.result: Optional[Dict[str, Any]] = None
        self.created_at = time.time()
        self.cancelled = False

    def to_dict(self) -> Dict[str, Any]:
        return {
            "taskId": self.task_id,
            "videoId": self.video_id,
            "mediaType": self.media_type,
            "quality": self.quality,
            "title": self.title,
            "artist": self.artist,
            "thumbnailUrl": self.thumbnail_url,
            "status": self.status,
            "percent": self.percent,
            "downloadedFormatted": self.downloaded_formatted,
            "totalFormatted": self.total_formatted,
            "speedFormatted": self.speed_formatted,
            "etaFormatted": self.eta_formatted,
            "errorMessage": self.error_message,
            "result": self.result,
            "createdAt": self.created_at
        }

class TaskManager:
    def __init__(self, max_workers: int = 4):
        self.tasks: Dict[str, Task] = {}
        self.executor = ThreadPoolExecutor(max_workers=max_workers)

    def add_task(self, video_id: str, media_type: str, quality: str, title: str = "", artist: str = "", thumbnail_url: str = "") -> Task:
        task_id = str(uuid.uuid4())[:8]
        task = Task(task_id, video_id, media_type, quality, title, artist, thumbnail_url)
        self.tasks[task_id] = task
        self.executor.submit(self._run_task, task)
        return task

    def get_task(self, task_id: str) -> Optional[Task]:
        return self.tasks.get(task_id)

    def list_tasks(self) -> list[Dict[str, Any]]:
        return [t.to_dict() for t in sorted(self.tasks.values(), key=lambda x: x.created_at, reverse=True)]

    def cancel_task(self, task_id: str) -> bool:
        task = self.tasks.get(task_id)
        if task and task.status in ["QUEUED", "DOWNLOADING", "CONVERTING"]:
            task.cancelled = True
            task.status = "CANCELLED"
            task.error_message = "Cancelled by user"
            return True
        return False

    def _run_task(self, task: Task):
        def progress_callback(data: Dict[str, Any]):
            task.status = data.get("status", task.status)
            task.percent = data.get("percent", task.percent)
            task.downloaded_formatted = data.get("downloadedFormatted", task.downloaded_formatted)
            task.total_formatted = data.get("totalFormatted", task.total_formatted)
            task.speed_formatted = data.get("speedFormatted", task.speed_formatted)
            task.eta_formatted = data.get("etaFormatted", task.eta_formatted)

        def cancel_checker() -> bool:
            return task.cancelled

        try:
            task.status = "DOWNLOADING"
            result = ytdlp_service.download_media(
                task_id=task.task_id,
                video_id=task.video_id,
                media_type=task.media_type,
                quality=task.quality,
                progress_callback=progress_callback,
                cancel_checker=cancel_checker
            )
            task.result = result
            task.status = "COMPLETED"
            task.percent = 100.0
            task.downloaded_formatted = result.get("filesizeFormatted", "")
            task.total_formatted = result.get("filesizeFormatted", "")
        except Exception as e:
            if not task.cancelled:
                logger.error(f"Task {task.task_id} failed: {e}")
                task.status = "FAILED"
                task.error_message = str(e)

task_manager = TaskManager()
