import asyncio
from fastapi import APIRouter, HTTPException
from ..services.ytdlp_service import ytdlp_service

router = APIRouter(prefix="/api", tags=["info"])

@router.get("/info/{video_id}")
async def get_video_info(video_id: str):
    if not video_id or len(video_id) < 3:
        raise HTTPException(status_code=400, detail="Invalid YouTube video ID")
    try:
        loop = asyncio.get_event_loop()
        info = await loop.run_in_executor(None, ytdlp_service.get_info, video_id)
        return {
            "success": True,
            "data": info
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to fetch video info: {str(e)}")

@router.get("/stream/{video_id}")
async def get_stream_data(video_id: str):
    if not video_id or len(video_id) < 3:
        raise HTTPException(status_code=400, detail="Invalid YouTube video ID")
    try:
        loop = asyncio.get_event_loop()
        info = await loop.run_in_executor(None, ytdlp_service.get_stream_info, video_id)
        return {
            "success": True,
            "data": info
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to fetch stream info: {str(e)}")
