from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from .config import settings
from .routers import search, info, download, separate

app = FastAPI(
    title="KIFFLY MUSIC API",
    description="Backend API for KIFFLY MUSIC Player - YouTube Data API & yt-dlp integration",
    version="1.0.0"
)

# CORS middleware
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Include Routers
app.include_router(search.router)
app.include_router(info.router)
app.include_router(download.router)
app.include_router(separate.router)

# Mount downloads directory
app.mount("/downloads", StaticFiles(directory=str(settings.download_dir)), name="downloads")

@app.get("/")
async def root():
    return {
        "app": "KIFFLY MUSIC BACKEND",
        "version": "1.0.0",
        "status": "online",
        "docs": "/docs"
    }

@app.get("/health")
async def health():
    return {
        "status": "healthy",
        "download_dir": str(settings.download_dir),
        "youtube_api_configured": bool(settings.youtube_api_key),
        "ytdlp_source": settings.ytdlp_source
    }
