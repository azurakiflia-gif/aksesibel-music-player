import re
import json
import logging
from typing import List, Dict, Any, Optional
import httpx
from ..config import settings

logger = logging.getLogger("kiffly.youtube")

def format_duration(seconds: Optional[int]) -> str:
    if seconds is None or seconds <= 0:
        return "00:00"
    m, s = divmod(int(seconds), 60)
    h, m = divmod(m, 60)
    if h > 0:
        return f"{h:02d}:{m:02d}:{s:02d}"
    return f"{m:02d}:{s:02d}"

def parse_iso8601_duration(iso_duration: str) -> int:
    match = re.match(r'PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?', iso_duration)
    if not match:
        return 0
    hours = int(match.group(1) or 0)
    minutes = int(match.group(2) or 0)
    seconds = int(match.group(3) or 0)
    return hours * 3600 + minutes * 60 + seconds

class YouTubeService:
    def __init__(self):
        self.api_key = settings.youtube_api_key

    async def search(self, query: str, max_results: int = 25) -> List[Dict[str, Any]]:
        query = query.strip()
        if not query:
            return []

        # Try official YouTube Data API v3 first if API key is configured
        if self.api_key:
            try:
                results = await self._search_via_api(query, max_results)
                if results:
                    return results
            except Exception as e:
                logger.warning(f"YouTube Data API error: {e}. Falling back to direct scrape search.")

        # Direct YouTube Search via scraping (No yt-dlp dependency)
        return await self._search_via_direct_scrape(query, max_results)

    async def _search_via_direct_scrape(self, query: str, max_results: int = 25) -> List[Dict[str, Any]]:
        headers = {
            "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            "Accept-Language": "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7"
        }
        try:
            async with httpx.AsyncClient(headers=headers, timeout=12.0) as client:
                url = "https://www.youtube.com/results"
                resp = await client.get(url, params={"search_query": query})
                if resp.status_code != 200:
                    return []

                html = resp.text
                match = re.search(r"var ytInitialData = ({.*?});</script>", html)
                if not match:
                    return []

                data = json.loads(match.group(1))
                results = []

                contents = (
                    data.get("contents", {})
                    .get("twoColumnSearchResultsRenderer", {})
                    .get("primaryContents", {})
                    .get("sectionListRenderer", {})
                    .get("contents", [])
                )

                for section in contents:
                    items = section.get("itemSectionRenderer", {}).get("contents", [])
                    for item in items:
                        video_render = item.get("videoRenderer")
                        if not video_render:
                            continue

                        v_id = video_render.get("videoId")
                        if not v_id:
                            continue

                        title_obj = video_render.get("title", {})
                        title = ""
                        if "runs" in title_obj and title_obj["runs"]:
                            title = title_obj["runs"][0].get("text", "")
                        elif "simpleText" in title_obj:
                            title = title_obj.get("simpleText", "")

                        artist = ""
                        owner_text = video_render.get("ownerText", {})
                        if "runs" in owner_text and owner_text["runs"]:
                            artist = owner_text["runs"][0].get("text", "")

                        dur_text = video_render.get("lengthText", {}).get("simpleText", "00:00")
                        dur_sec = 0
                        if dur_text and ":" in dur_text:
                            parts = dur_text.split(":")
                            if len(parts) == 2:
                                dur_sec = int(parts[0]) * 60 + int(parts[1])
                            elif len(parts) == 3:
                                dur_sec = int(parts[0]) * 3600 + int(parts[1]) * 60 + int(parts[2])

                        thumb = f"https://i.ytimg.com/vi/{v_id}/hqdefault.jpg"
                        thumbnails = video_render.get("thumbnail", {}).get("thumbnails", [])
                        if thumbnails:
                            thumb = thumbnails[-1].get("url", thumb)

                        results.append({
                            "id": v_id,
                            "title": title or "Unknown Title",
                            "artist": artist or "YouTube Music",
                            "thumbnailUrl": thumb,
                            "duration": dur_text or format_duration(dur_sec),
                            "durationSeconds": dur_sec,
                            "publishedAt": ""
                        })

                        if len(results) >= max_results:
                            break
                    if len(results) >= max_results:
                        break

                return results
        except Exception as e:
            logger.error(f"Direct scrape search error: {e}")
            return []

    async def _search_via_api(self, query: str, max_results: int) -> List[Dict[str, Any]]:
        async with httpx.AsyncClient(timeout=10.0) as client:
            search_url = "https://www.googleapis.com/youtube/v3/search"
            params = {
                "part": "snippet",
                "q": query,
                "type": "video",
                "maxResults": min(max_results, 50),
                "key": self.api_key
            }
            resp = await client.get(search_url, params=params)
            if resp.status_code != 200:
                raise RuntimeError(f"YouTube API responded with {resp.status_code}: {resp.text}")

            data = resp.json()
            items = data.get("items", [])
            if not items:
                return []

            video_ids = [item["id"]["videoId"] for item in items if "videoId" in item.get("id", {})]
            if not video_ids:
                return []

            videos_url = "https://www.googleapis.com/youtube/v3/videos"
            video_params = {
                "part": "contentDetails,statistics,snippet",
                "id": ",".join(video_ids),
                "key": self.api_key
            }
            detail_resp = await client.get(videos_url, params=video_params)
            details_map = {}
            if detail_resp.status_code == 200:
                for v in detail_resp.json().get("items", []):
                    details_map[v["id"]] = v

            results = []
            for item in items:
                v_id = item["id"].get("videoId")
                if not v_id:
                    continue
                snippet = item.get("snippet", {})
                detail = details_map.get(v_id, {})
                content_details = detail.get("contentDetails", {})

                duration_iso = content_details.get("duration", "PT0S")
                duration_sec = parse_iso8601_duration(duration_iso)

                thumbnails = snippet.get("thumbnails", {})
                thumb_url = (
                    thumbnails.get("high", {}).get("url")
                    or thumbnails.get("medium", {}).get("url")
                    or thumbnails.get("default", {}).get("url")
                    or f"https://i.ytimg.com/vi/{v_id}/hqdefault.jpg"
                )

                results.append({
                    "id": v_id,
                    "title": snippet.get("title", "Unknown Title"),
                    "artist": snippet.get("channelTitle", "Unknown Artist"),
                    "thumbnailUrl": thumb_url,
                    "duration": format_duration(duration_sec),
                    "durationSeconds": duration_sec,
                    "publishedAt": snippet.get("publishedAt", "")
                })
            return results

    async def get_recommendations(self) -> List[Dict[str, Any]]:
        return await self.search("lagu indonesia terpopuler hits terbaru", max_results=20)

youtube_service = YouTubeService()
