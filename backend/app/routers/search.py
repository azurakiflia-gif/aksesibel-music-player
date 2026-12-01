from fastapi import APIRouter, Query, HTTPException
from ..services.youtube_service import youtube_service

router = APIRouter(prefix="/api", tags=["search"])

@router.get("/search")
async def search_tracks(q: str = Query(..., min_length=1, description="Search query string"), max_results: int = Query(25, ge=1, le=50)):
    try:
        results = await youtube_service.search(q, max_results=max_results)
        return {
            "success": True,
            "query": q,
            "count": len(results),
            "results": results
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to search: {str(e)}")

@router.get("/recommendations")
async def get_recommendations():
    try:
        results = await youtube_service.get_recommendations()
        return {
            "success": True,
            "count": len(results),
            "results": results
        }
    except Exception as e:
        raise HTTPException(status_code=500, detail=f"Failed to load recommendations: {str(e)}")
