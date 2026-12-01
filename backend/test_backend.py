import asyncio
from app.services.youtube_service import youtube_service
from app.services.ytdlp_service import ytdlp_service

async def test_search():
    print("Testing search...")
    results = await youtube_service.search("Alan Walker Faded", max_results=3)
    print(f"Search found {len(results)} items:")
    for r in results:
        print(f" - [{r['id']}] {r['title']} by {r['artist']} ({r['duration']})")
    assert len(results) > 0, "No search results returned"
    print("Search test PASSED!")

if __name__ == "__main__":
    asyncio.run(test_search())
