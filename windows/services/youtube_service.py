from __future__ import annotations

import concurrent.futures
import json
import logging
import random
import re
import threading
import time
from dataclasses import dataclass, field
from pathlib import Path
from typing import Dict, List, Optional, Tuple

import httpx
import yt_dlp

from windows.core.config import default_cache_dir
from windows.core.models import (
    DEFAULT_AUDIO_QUALITY_CODE,
    Song,
    format_duration,
    get_audio_quality_option,
)
from windows.services.cache_manager import AudioCacheManager, MAX_CACHE_BYTES

logger = logging.getLogger("kiffly.youtube")

DESKTOP_UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)

MUSIC_SEED_QUERIES: List[str] = [
    "musik indonesia terbaru hits",
    "lagu pop indonesia populer",
    "lofi chill music mix",
    "musik akustik santai indonesia",
    "lagu barat populer hits",
    "top music hits playlist",
]


@dataclass(frozen=True)
class ResolvedAudioStream:
    video_id: str
    url: str
    user_agent: str
    ext: str
    expires_at: float
    http_headers: Dict[str, str] = field(default_factory=dict)
    extra_audio_url: str = ""


SEARCH_FILTER_RELEVANCE = "relevance"
SEARCH_FILTER_NEWEST = "newest"
SEARCH_FILTER_VIEWS = "views"
SEARCH_FILTER_CHANNEL = "channel"

_SEARCH_SP_CODES: Dict[str, str] = {
    SEARCH_FILTER_NEWEST: "CAISAhAB",
    SEARCH_FILTER_VIEWS: "CAMSAhAB",
}


def _video_renderer_to_song(
    vr: dict,
    fallback_artist: str = "YouTube",
    fallback_channel_id: str = "",
) -> Optional[Song]:
    vid = vr.get("videoId", "")
    if not vid:
        return None
    title_runs = vr.get("title", {}).get("runs") or []
    title = "".join(r.get("text", "") for r in title_runs).strip()
    if not title:
        title = vr.get("title", {}).get("simpleText", "").strip()
    if not title:
        return None

    owner_runs = (
        vr.get("ownerText", {}).get("runs")
        or vr.get("shortBylineText", {}).get("runs")
        or []
    )
    artist = owner_runs[0].get("text", "").strip() if owner_runs else ""
    channel_id = (
        owner_runs[0]
        .get("navigationEndpoint", {})
        .get("browseEndpoint", {})
        .get("browseId", "")
        if owner_runs
        else ""
    )
    if not artist:
        artist = fallback_artist or "YouTube"
    if not channel_id:
        channel_id = fallback_channel_id

    dur_text = (vr.get("lengthText") or {}).get("simpleText", "").strip()
    dur_sec = _parse_clock_seconds(dur_text)
    if not dur_text:
        dur_text = "LIVE" if vr.get("badges") else "00:00"

    thumbs = vr.get("thumbnail", {}).get("thumbnails") or []
    thumb_url = thumbs[-1].get("url", "") if thumbs else f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg"
    return Song(
        id=vid,
        title=title,
        artist=artist,
        duration=dur_text,
        duration_seconds=dur_sec,
        thumbnail_url=thumb_url,
        is_downloaded=False,
        channel_id=channel_id,
    )


def parse_youtube_search_html(html: str, max_results: int = 25) -> List[Song]:
    """Extracts video songs from YouTube search HTML (`ytInitialData`)."""
    match = re.search(r"var ytInitialData = (\{.*?\});</script>", html)
    if not match:
        return []
    try:
        data = json.loads(match.group(1))
    except Exception:
        return []

    contents = (
        data.get("contents", {})
        .get("twoColumnSearchResultsRenderer", {})
        .get("primaryContents", {})
        .get("sectionListRenderer", {})
        .get("contents", [])
    )

    results: List[Song] = []
    seen: set[str] = set()
    for section in contents:
        items = section.get("itemSectionRenderer", {}).get("contents", [])
        for item in items:
            vr = item.get("videoRenderer")
            if not vr:
                continue
            song = _video_renderer_to_song(vr)
            if not song or song.id in seen:
                continue
            seen.add(song.id)
            results.append(song)
            if len(results) >= max_results:
                return results
    return results


def parse_channel_search_html(
    html: str,
    channel_name: str = "",
    channel_id: str = "",
    max_results: int = 25,
) -> List[Song]:
    """Extracts video songs from a YouTube channel `/videos` or `/search` HTML page."""
    match = re.search(r"var ytInitialData = (\{.*?\});</script>", html)
    if not match:
        return []
    try:
        data = json.loads(match.group(1))
    except Exception:
        return []

    meta = data.get("metadata", {}).get("channelMetadataRenderer", {})
    ch_name = (meta.get("title") or channel_name or "YouTube").strip()
    ch_id = (meta.get("externalId") or channel_id or "").strip()

    results: List[Song] = []
    seen: set[str] = set()
    stack: list = [data]
    while stack:
        cur = stack.pop()
        if isinstance(cur, dict):
            vr = cur.get("videoRenderer")
            if isinstance(vr, dict):
                song = _video_renderer_to_song(
                    vr,
                    fallback_artist=ch_name,
                    fallback_channel_id=ch_id,
                )
                if song and song.id not in seen:
                    seen.add(song.id)
                    results.append(song)
                    if len(results) >= max_results:
                        return results
            # Traverse children in reverse so popped order preserves original document order
            vals = list(cur.values())
            for v in reversed(vals):
                if isinstance(v, (dict, list)):
                    stack.append(v)
        elif isinstance(cur, list):
            for v in reversed(cur):
                if isinstance(v, (dict, list)):
                    stack.append(v)
    return results


def parse_channel_lookup_html(html: str) -> Tuple[str, str]:
    """Extracts the top `(channel_id, channel_title)` from YouTube channel search (`sp=EgIQAg==`)."""
    match = re.search(r"var ytInitialData = (\{.*?\});</script>", html)
    if not match:
        return "", ""
    try:
        data = json.loads(match.group(1))
    except Exception:
        return "", ""

    contents = (
        data.get("contents", {})
        .get("twoColumnSearchResultsRenderer", {})
        .get("primaryContents", {})
        .get("sectionListRenderer", {})
        .get("contents", [])
    )
    for section in contents:
        for item in section.get("itemSectionRenderer", {}).get("contents", []):
            cr = item.get("channelRenderer")
            if not cr:
                continue
            cid = (cr.get("channelId") or "").strip()
            title = (cr.get("title", {}).get("simpleText") or "").strip()
            if not title:
                runs = cr.get("title", {}).get("runs") or []
                title = "".join(r.get("text", "") for r in runs).strip()
            if cid:
                return cid, title
    return "", ""


def _parse_clock_seconds(clock: str) -> int:
    if not clock or ":" not in clock:
        return 0
    parts = [p.strip() for p in clock.split(":")]
    try:
        nums = [int(p) for p in parts]
    except ValueError:
        return 0
    if len(nums) == 2:
        return nums[0] * 60 + nums[1]
    if len(nums) == 3:
        return nums[0] * 3600 + nums[1] * 60 + nums[2]
    return 0


class YouTubeService:
    """Handles YouTube search, recommendations, fast stream resolution, and LRU disk cache."""

    def __init__(self, cache_dir: Optional[Path] = None, account_service=None) -> None:
        self.cache_dir = Path(cache_dir) if cache_dir else default_cache_dir()
        self.cache_dir.mkdir(parents=True, exist_ok=True)
        self.account_service = account_service
        self.preferred_audio_quality: str = DEFAULT_AUDIO_QUALITY_CODE
        self._stream_cache: Dict[str, ResolvedAudioStream] = {}
        self._lock = threading.RLock()
        self.cache_manager = AudioCacheManager(
            cache_dir=self.cache_dir,
            resolve_fn=lambda vid, refresh: self.resolve_stream(
                vid, audio_only=True, force_refresh=refresh
            ),
        )

    def _search_headers(self) -> Dict[str, str]:
        return {
            "User-Agent": DESKTOP_UA,
            "Accept-Language": "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7",
        }

    def _resolve_channel_base_url(
        self,
        client: httpx.Client,
        channel_query: str = "",
        channel_id: str = "",
    ) -> Tuple[str, str, str]:
        """Returns `(base_url, resolved_channel_id, channel_label)` for single-channel search."""
        cid = (channel_id or "").strip()
        cq = (channel_query or "").strip()
        if cid.startswith("UC"):
            return f"https://www.youtube.com/channel/{cid}", cid, cq or cid

        if "youtube.com/channel/" in cq:
            m = re.search(r"youtube\.com/channel/(UC[A-Za-z0-9_-]+)", cq)
            if m:
                cid = m.group(1)
                return f"https://www.youtube.com/channel/{cid}", cid, cq
        if cq.startswith("UC") and len(cq) >= 20 and " " not in cq:
            return f"https://www.youtube.com/channel/{cq}", cq, cq
        if cq.startswith("@") and " " not in cq:
            return f"https://www.youtube.com/{cq}", "", cq
        if "youtube.com/@" in cq:
            m = re.search(r"youtube\.com/(@[A-Za-z0-9_.-]+)", cq)
            if m:
                handle = m.group(1)
                return f"https://www.youtube.com/{handle}", "", handle

        if cq:
            try:
                resp = client.get(
                    "https://www.youtube.com/results",
                    params={"search_query": cq, "sp": "EgIQAg=="},
                )
                if resp.status_code == 200:
                    found_id, found_title = parse_channel_lookup_html(resp.text)
                    if found_id:
                        return f"https://www.youtube.com/channel/{found_id}", found_id, found_title or cq
            except Exception as exc:
                logger.warning("Channel lookup failed for '%s': %s", cq, exc)
        return "", "", cq

    def _search_in_channel(
        self,
        client: httpx.Client,
        query: str,
        max_results: int,
        channel_query: str = "",
        channel_id: str = "",
    ) -> List[Song]:
        base_url, resolved_id, ch_label = self._resolve_channel_base_url(
            client,
            channel_query=channel_query,
            channel_id=channel_id,
        )
        if base_url:
            try:
                if query:
                    resp = client.get(f"{base_url}/search", params={"query": query})
                else:
                    resp = client.get(f"{base_url}/videos")
                if resp.status_code == 200:
                    songs = parse_channel_search_html(
                        resp.text,
                        channel_name=ch_label,
                        channel_id=resolved_id,
                        max_results=max_results,
                    )
                    if songs:
                        return songs
            except Exception as exc:
                logger.warning("Channel search failed (%s): %s", base_url, exc)

        # Fallback: standard search + strict artist/channel filtering
        combined = f"{query} {channel_query}".strip()
        if not combined:
            return []
        resp = client.get("https://www.youtube.com/results", params={"search_query": combined})
        if resp.status_code == 200:
            raw = parse_youtube_search_html(resp.text, max_results=max_results * 2)
            needle = (channel_query or "").strip().lstrip("@").casefold()
            cid_needle = (resolved_id or channel_id or "").strip()
            filtered = [
                s
                for s in raw
                if (cid_needle and s.channel_id == cid_needle)
                or (needle and needle in s.artist.casefold())
            ]
            if filtered:
                return filtered[:max_results]
        return []

    def search(
        self,
        query: str,
        max_results: int = 25,
        sort_filter: str = SEARCH_FILTER_RELEVANCE,
        channel_query: str = "",
        channel_id: str = "",
    ) -> List[Song]:
        trimmed = query.strip()
        ch_q = channel_query.strip()
        ch_id = channel_id.strip()
        if sort_filter != SEARCH_FILTER_CHANNEL and not trimmed:
            return []
        if sort_filter == SEARCH_FILTER_CHANNEL and not trimmed and not ch_q and not ch_id:
            return []

        headers = self._search_headers()
        try:
            with httpx.Client(headers=headers, timeout=12.0, follow_redirects=True) as client:
                if sort_filter == SEARCH_FILTER_CHANNEL or ch_q or ch_id:
                    return self._search_in_channel(
                        client,
                        query=trimmed,
                        max_results=max_results,
                        channel_query=ch_q or trimmed,
                        channel_id=ch_id,
                    )

                params: Dict[str, str] = {"search_query": trimmed}
                sp = _SEARCH_SP_CODES.get(sort_filter)
                if sp:
                    params["sp"] = sp
                resp = client.get("https://www.youtube.com/results", params=params)
                if resp.status_code == 200:
                    songs = parse_youtube_search_html(resp.text, max_results=max_results)
                    if songs:
                        return songs
        except Exception as exc:
            logger.warning("Direct HTML search failed: %s", exc)

        fallback_q = f"{trimmed} {ch_q}".strip() if sort_filter == SEARCH_FILTER_CHANNEL else trimmed
        return self._search_ytdlp(fallback_q, max_results=max_results) if fallback_q else []

    def _search_ytdlp(self, query: str, max_results: int) -> List[Song]:
        opts = {
            "quiet": True,
            "no_warnings": True,
            "extract_flat": True,
            "skip_download": True,
        }
        try:
            with yt_dlp.YoutubeDL(opts) as ydl:
                info = ydl.extract_info(f"ytsearch{max_results}:{query}", download=False)
            entries = info.get("entries") or []
            out: List[Song] = []
            for entry in entries:
                vid = entry.get("id") or ""
                title = (entry.get("title") or "").strip()
                if not vid or not title:
                    continue
                dur_sec = int(entry.get("duration") or 0)
                artist = (entry.get("uploader") or entry.get("channel") or "YouTube").strip()
                out.append(
                    Song(
                        id=vid,
                        title=title,
                        artist=artist,
                        duration=format_duration(dur_sec),
                        duration_seconds=dur_sec,
                        thumbnail_url=entry.get("thumbnail") or f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
                    )
                )
            return out
        except Exception as exc:
            logger.warning("yt-dlp search failed: %s", exc)
            return []

    def get_recommendations(self, music_only: bool = True, force_next_seed: bool = False) -> List[Song]:
        if self.account_service is not None and self.account_service.auth.is_logged_in:
            try:
                page = self.account_service.fetch_personalized_recommendations(music_only=music_only)
                if page.songs:
                    return page.songs
            except Exception as exc:
                logger.debug("Personalized feed unavailable, falling back to public seeds: %s", exc)

        seeds = MUSIC_SEED_QUERIES if music_only else [
            "video trending indonesia terbaru",
            "musik populer indonesia",
            "hiburan musik terbaru",
        ]
        seed = random.choice(seeds) if force_next_seed else seeds[0]
        return self.search(seed, max_results=20)

    def get_cached_file(self, video_id: str) -> Optional[Path]:
        return self.cache_manager.get_cached_file(video_id)

    @staticmethod
    def _probe_stream_url(url: str, headers: Dict[str, str]) -> bool:
        """Verifies a resolved stream URL accepts HTTP Range bytes (rejects 403/404/timeout)."""
        probe_headers = {**headers, "Range": "bytes=0-1023"}
        try:
            with httpx.Client(headers=probe_headers, timeout=5.0, follow_redirects=True) as client:
                with client.stream("GET", url) as resp:
                    if resp.status_code in (200, 206):
                        return True
                    logger.warning("Stream probe rejected HTTP %s for %s", resp.status_code, url[:80])
                    return False
        except Exception as exc:
            logger.warning("Stream probe failed: %s", exc)
            return False

    @staticmethod
    def _collect_stream_candidates(
        info: dict,
        audio_only: bool,
        audio_quality: str = DEFAULT_AUDIO_QUALITY_CODE,
    ) -> List[Tuple[str, str, Dict[str, str], str]]:
        """Collects deduplicated (url, ext, http_headers, extra_audio_url) candidates from yt-dlp info."""
        candidates: List[Tuple[str, str, Dict[str, str], str]] = []
        seen_keys: set[Tuple[str, str]] = set()
        base_headers = dict(info.get("http_headers") or {})
        quality = get_audio_quality_option(audio_quality).code

        def _add(
            cand_url: Optional[str],
            cand_ext: Optional[str],
            cand_hdrs: Optional[dict],
            extra_audio: str = "",
        ) -> None:
            if not cand_url:
                return
            key = (cand_url, extra_audio)
            if key in seen_keys:
                return
            seen_keys.add(key)
            hdrs = dict(cand_hdrs or base_headers)
            candidates.append((cand_url, str(cand_ext or ("m4a" if audio_only else "mp4")), hdrs, extra_audio))

        rfs = info.get("requested_formats") or []
        if not audio_only:
            video_rf = next((rf for rf in rfs if rf.get("vcodec") not in (None, "none") and rf.get("url")), None)
            audio_rf = next((rf for rf in rfs if rf.get("acodec") not in (None, "none") and rf.get("url")), None)
            if video_rf and audio_rf and video_rf.get("url") != audio_rf.get("url"):
                _add(
                    video_rf.get("url"),
                    video_rf.get("ext"),
                    video_rf.get("http_headers"),
                    extra_audio=str(audio_rf.get("url")),
                )
            _add(info.get("url"), info.get("ext"), info.get("http_headers"))
            fmts = list(info.get("formats") or [])
            muxed = [
                f
                for f in fmts
                if f.get("url")
                and f.get("vcodec") not in (None, "none")
                and f.get("acodec") not in (None, "none")
            ]
            muxed.sort(key=lambda f: -(float(f.get("height") or 0)))
            for f in muxed:
                _add(f.get("url"), f.get("ext"), f.get("http_headers"))
            return candidates

        fmts = list(info.get("formats") or [])
        audio_fmts = [
            f
            for f in fmts
            if f.get("url") and f.get("acodec") not in (None, "none")
        ]

        if quality == "low":
            audio_fmts.sort(
                key=lambda f: (
                    0 if f.get("vcodec") in (None, "none") else 1,
                    0 if str(f.get("protocol", "")).startswith("http") else 1,
                    0 if 0 < float(f.get("abr") or f.get("tbr") or 0) <= 85 else 1,
                    float(f.get("abr") or f.get("tbr") or 9999),
                )
            )
            for f in audio_fmts:
                _add(f.get("url"), f.get("ext"), f.get("http_headers"))
        elif quality == "medium":
            audio_fmts.sort(
                key=lambda f: (
                    0 if f.get("vcodec") in (None, "none") else 1,
                    0 if str(f.get("protocol", "")).startswith("http") else 1,
                    0 if 0 < float(f.get("abr") or f.get("tbr") or 0) <= 145 else 1,
                    -(float(f.get("abr") or f.get("tbr") or 0)),
                )
            )
            for f in audio_fmts:
                _add(f.get("url"), f.get("ext"), f.get("http_headers"))
        elif quality == "high":
            audio_fmts.sort(
                key=lambda f: (
                    0 if f.get("vcodec") in (None, "none") else 1,
                    0 if str(f.get("protocol", "")).startswith("http") else 1,
                    -(float(f.get("abr") or f.get("tbr") or 0)),
                    0 if f.get("ext") in ("opus", "webm", "m4a") else 1,
                )
            )
            for f in audio_fmts:
                _add(f.get("url"), f.get("ext"), f.get("http_headers"))

        _add(info.get("url"), info.get("ext"), info.get("http_headers"))

        for rf in rfs:
            if rf.get("acodec") in (None, "none"):
                continue
            _add(rf.get("url"), rf.get("ext"), rf.get("http_headers"))
        for rf in rfs:
            _add(rf.get("url"), rf.get("ext"), rf.get("http_headers"))

        if quality == "auto":
            audio_fmts.sort(
                key=lambda f: (
                    0 if f.get("vcodec") in (None, "none") else 1,
                    0 if str(f.get("protocol", "")).startswith("http") else 1,
                    0 if f.get("ext") in ("m4a", "webm", "opus") else 1,
                    -(float(f.get("abr") or f.get("tbr") or 0)),
                )
            )
            for f in audio_fmts:
                _add(f.get("url"), f.get("ext"), f.get("http_headers"))

        return candidates

    def resolve_stream(
        self,
        video_id: str,
        audio_only: bool = True,
        force_refresh: bool = False,
        audio_quality: Optional[str] = None,
    ) -> Optional[ResolvedAudioStream]:
        if not video_id or video_id.startswith("local_"):
            return None
        quality = get_audio_quality_option(audio_quality or self.preferred_audio_quality).code
        cache_key = f"{video_id}:{1 if audio_only else 0}:{quality}"
        now = time.time()
        with self._lock:
            if force_refresh:
                self._stream_cache.pop(cache_key, None)
            else:
                cached = self._stream_cache.get(cache_key)
                if cached and cached.expires_at > now:
                    return cached

        if audio_only:
            if quality == "low":
                audio_fmt = "bestaudio[abr<=80]/bestaudio[abr<=96]/bestaudio/best"
            elif quality == "medium":
                audio_fmt = "bestaudio[abr<=145]/bestaudio[ext=m4a][abr<=145]/bestaudio/best"
            elif quality == "high":
                audio_fmt = "bestaudio/bestaudio[ext=webm]/bestaudio[ext=m4a]/best"
            else:
                audio_fmt = "bestaudio[ext=m4a]/bestaudio[ext=webm]/bestaudio/best"
            attempts = [
                (None, audio_fmt),
                ({"youtube": {"player_client": ["web", "mweb"]}}, audio_fmt),
                ({"youtube": {"player_client": ["ios", "android_vr"]}}, audio_fmt),
                ({"youtube": {"player_client": ["tv"]}}, audio_fmt),
            ]
        else:
            video_fmt = "bestvideo[height<=720][vcodec^=avc]+bestaudio[ext=m4a]/best[ext=mp4][vcodec!=none][acodec!=none]/bestvideo[height<=720]+bestaudio/best"
            attempts = [
                (None, video_fmt),
                ({"youtube": {"player_client": ["web", "mweb"]}}, video_fmt),
                ({"youtube": {"player_client": ["ios", "android_vr"]}}, "best[ext=mp4]/best"),
                ({"youtube": {"player_client": ["tv"]}}, video_fmt),
            ]
        for extra_args, fmt in attempts:
            opts: dict = {
                "quiet": True,
                "no_warnings": True,
                "format": fmt,
                "noplaylist": True,
                "skip_download": True,
            }
            if extra_args:
                opts["extractor_args"] = extra_args
            try:
                with yt_dlp.YoutubeDL(opts) as ydl:
                    info = ydl.extract_info(f"https://www.youtube.com/watch?v={video_id}", download=False)
                if not isinstance(info, dict):
                    continue
                for url, ext, headers, extra_audio in self._collect_stream_candidates(
                    info,
                    audio_only=audio_only,
                    audio_quality=quality,
                ):
                    if not self._probe_stream_url(url, headers):
                        continue
                    if extra_audio and not self._probe_stream_url(extra_audio, headers):
                        continue
                    ua = headers.get("User-Agent") or DESKTOP_UA
                    stream = ResolvedAudioStream(
                        video_id=video_id,
                        url=url,
                        user_agent=ua,
                        ext=ext,
                        expires_at=time.time() + 15 * 60,
                        http_headers=headers,
                        extra_audio_url=extra_audio,
                    )
                    with self._lock:
                        self._stream_cache[cache_key] = stream
                    return stream
            except Exception as exc:
                logger.warning("resolve_stream failed for %s (%s): %s", video_id, extra_args, exc)
        return None

    def clear_stream_cache(self) -> None:
        with self._lock:
            self._stream_cache.clear()

    def ensure_cached_async(
        self,
        video_id: str,
        stream: Optional[ResolvedAudioStream] = None,
    ) -> Optional[concurrent.futures.Future]:
        return self.cache_manager.ensure_cached_async(video_id, stream=stream)

    def shutdown(self) -> None:
        self.cache_manager.shutdown()

    def _download_cache_blocking(
        self,
        video_id: str,
        stream: Optional[ResolvedAudioStream] = None,
    ) -> Optional[Path]:
        return self.cache_manager.download_blocking(video_id, stream=stream)

    def _enforce_cache_limit(self) -> None:
        self.cache_manager.enforce_cache_limit()
