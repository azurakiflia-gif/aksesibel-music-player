from __future__ import annotations

import json
import logging
import re
from dataclasses import dataclass
from typing import Any, Dict, List, Optional, Tuple

import httpx

from windows.core.models import Song, format_duration
from windows.services.youtube_auth import (
    YouTubeAuthManager,
    has_required_youtube_auth_cookies,
    normalize_playlist_id,
    sanitize_privacy_status,
)
from windows.services.youtube_service import DESKTOP_UA

logger = logging.getLogger("kiffly.yt_account")

DEFAULT_CLIENT_VERSION = "2.20241201.00.00"
MUSIC_CLIENT_VERSION = "1.20241201.01.00"


@dataclass(frozen=True)
class YouTubePlaylistInfo:
    id: str
    title: str
    video_count_text: str = ""
    privacy_status: str = "PRIVATE"
    is_system: bool = False


@dataclass(frozen=True)
class YouTubePlaylistEntry:
    song: Song
    set_video_id: Optional[str] = None


@dataclass(frozen=True)
class YouTubeFeedResult:
    songs: List[Song]
    continuation_token: Optional[str] = None
    is_personalized: bool = True
    is_music_only: bool = True
    feed_source: str = "youtube_music"


def parse_innertube_config(html: str) -> Dict[str, str]:
    def _m(pattern: str) -> str:
        found = re.search(pattern, html)
        return found.group(1) if found else ""

    return {
        "api_key": _m(r'"INNERTUBE_API_KEY"\s*:\s*"([^"]+)"'),
        "client_version": _m(r'"INNERTUBE_CLIENT_VERSION"\s*:\s*"([^"]+)"') or DEFAULT_CLIENT_VERSION,
        "visitor_data": _m(r'"VISITOR_DATA"\s*:\s*"([^"]+)"'),
        "auth_user": _m(r'"SESSION_INDEX"\s*:\s*"?([0-9]+)"?') or "0",
        "delegated_session_id": _m(r'"DELEGATED_SESSION_ID"\s*:\s*"([^"]+)"'),
    }


def _extract_text(el: Any) -> str:
    if not isinstance(el, dict):
        return ""
    if "simpleText" in el and isinstance(el["simpleText"], str):
        return el["simpleText"].strip()
    if "content" in el and isinstance(el["content"], str):
        return el["content"].strip()
    runs = el.get("runs")
    if isinstance(runs, list):
        return "".join(str(r.get("text", "")) for r in runs if isinstance(r, dict)).strip()
    return ""


def _find_object_by_key(el: Any, target_key: str) -> Optional[dict]:
    if isinstance(el, dict):
        if target_key in el and isinstance(el[target_key], dict):
            return el[target_key]
        for val in el.values():
            found = _find_object_by_key(val, target_key)
            if found is not None:
                return found
    elif isinstance(el, list):
        for item in el:
            found = _find_object_by_key(item, target_key)
            if found is not None:
                return found
    return None


def parse_account_profile_json(root: dict) -> Optional[Tuple[str, str, str]]:
    header = _find_object_by_key(root, "activeAccountHeaderRenderer")
    if not header:
        return None
    name = _extract_text(header.get("accountName")) or "Akun YouTube"
    handle = _extract_text(header.get("channelHandle")) or _extract_text(header.get("accountHandle"))
    email = _extract_text(header.get("email"))
    return name, handle, email


def extract_music_chip_token(root: dict) -> Optional[str]:
    token: Optional[str] = None

    def walk(el: Any) -> None:
        nonlocal token
        if token is not None:
            return
        if isinstance(el, dict):
            chip = el.get("chipCloudChipRenderer")
            if isinstance(chip, dict):
                label = _extract_text(chip.get("text")).strip().lower()
                if label in ("musik", "music"):
                    nav = chip.get("navigationEndpoint") or {}
                    cand = (
                        (nav.get("continuationCommand") or {}).get("token")
                        or ((nav.get("continuationEndpoint") or {}).get("continuationCommand") or {}).get("token")
                    )
                    if isinstance(cand, str) and cand.strip():
                        token = cand.strip()
                        return
            for v in el.values():
                walk(v)
        elif isinstance(el, list):
            for item in el:
                walk(item)

    walk(root)
    return token


def _parse_clock(text: str) -> int:
    if not text or ":" not in text:
        return 0
    try:
        parts = [int(p) for p in text.strip().split(":")]
    except ValueError:
        return 0
    if len(parts) == 2:
        return parts[0] * 60 + parts[1]
    if len(parts) == 3:
        return parts[0] * 3600 + parts[1] * 60 + parts[2]
    return 0


def parse_songs_recursively(root: Any, max_items: int = 80) -> List[Song]:
    songs: List[Song] = []
    seen: set[str] = set()

    def walk(el: Any) -> None:
        if len(songs) >= max_items:
            return
        if isinstance(el, dict):
            if "shortsLockupViewModel" in el or "reelItemRenderer" in el:
                return
            if isinstance(el.get("lockupViewModel"), dict):
                lvm = el["lockupViewModel"]
                ct = str(lvm.get("contentType") or "")
                vid = str(lvm.get("contentId") or "").strip()
                if (not ct or ct == "LOCKUP_CONTENT_TYPE_VIDEO") and len(vid) == 11 and vid not in seen:
                    meta = ((lvm.get("metadata") or {}).get("lockupMetadataViewModel")) or {}
                    title = str(((meta.get("title") or {}).get("content")) or "").strip()
                    if title:
                        seen.add(vid)
                        songs.append(
                            Song(
                                id=vid,
                                title=title,
                                artist="YouTube",
                                duration="00:00",
                                duration_seconds=0,
                                thumbnail_url=f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
                            )
                        )
                return

            for key in ("videoRenderer", "gridVideoRenderer", "playlistVideoRenderer", "musicResponsiveListItemRenderer"):
                renderer = el.get(key)
                if isinstance(renderer, dict):
                    vid = renderer.get("videoId") or (
                        (((renderer.get("overlay") or {}).get("musicItemThumbnailOverlayRenderer") or {})
                         .get("content") or {}).get("musicPlayButtonRenderer") or {}
                    ).get("playNavigationEndpoint", {}).get("watchEndpoint", {}).get("videoId")
                    if isinstance(vid, str) and vid.strip() and vid.strip() not in seen:
                        vid = vid.strip()
                        title = _extract_text(renderer.get("title"))
                        if not title and key == "musicResponsiveListItemRenderer":
                            cols = renderer.get("flexColumns") or []
                            if cols:
                                title = _extract_text(
                                    (cols[0].get("musicResponsiveListItemFlexColumnRenderer") or {}).get("text")
                                )
                        if title:
                            artist = (
                                _extract_text(renderer.get("ownerText"))
                                or _extract_text(renderer.get("shortBylineText"))
                                or "YouTube Music"
                            )
                            dur_text = _extract_text(renderer.get("lengthText")) or "00:00"
                            dur_sec = _parse_clock(dur_text)
                            seen.add(vid)
                            songs.append(
                                Song(
                                    id=vid,
                                    title=title,
                                    artist=artist,
                                    duration=dur_text if dur_text != "00:00" else format_duration(dur_sec),
                                    duration_seconds=dur_sec,
                                    thumbnail_url=f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
                                )
                            )
                    return

            for v in el.values():
                walk(v)
        elif isinstance(el, list):
            for item in el:
                walk(item)

    walk(root)
    return songs


def parse_playlists_json(root: Any) -> List[YouTubePlaylistInfo]:
    playlists: List[YouTubePlaylistInfo] = []
    seen: set[str] = set()

    def walk(el: Any) -> None:
        if isinstance(el, dict):
            lvm = el.get("lockupViewModel")
            if isinstance(lvm, dict) and lvm.get("contentType") == "LOCKUP_CONTENT_TYPE_PLAYLIST":
                pid = normalize_playlist_id(str(lvm.get("contentId") or ""))
                title = str(
                    (((lvm.get("metadata") or {}).get("lockupMetadataViewModel") or {}).get("title") or {}).get("content")
                    or ""
                ).strip()
                if pid and title and pid not in seen:
                    seen.add(pid)
                    playlists.append(
                        YouTubePlaylistInfo(
                            id=pid,
                            title=title,
                            is_system=pid in ("WL", "LL"),
                        )
                    )
                return

            for key in ("playlistRenderer", "gridPlaylistRenderer"):
                pr = el.get(key)
                if isinstance(pr, dict):
                    pid = normalize_playlist_id(str(pr.get("playlistId") or ""))
                    title = _extract_text(pr.get("title"))
                    cnt = _extract_text(pr.get("videoCountText")) or _extract_text(pr.get("videoCountShortText"))
                    if pid and title and pid not in seen:
                        seen.add(pid)
                        playlists.append(
                            YouTubePlaylistInfo(
                                id=pid,
                                title=title,
                                video_count_text=cnt,
                                is_system=pid in ("WL", "LL"),
                            )
                        )
                    return

            for v in el.values():
                walk(v)
        elif isinstance(el, list):
            for item in el:
                walk(item)

    walk(root)
    return playlists


def parse_playlist_detail_json(root: Any) -> List[YouTubePlaylistEntry]:
    entries: List[YouTubePlaylistEntry] = []
    seen: set[str] = set()

    def walk(el: Any) -> None:
        if len(entries) >= 300:
            return
        if isinstance(el, dict):
            pv = el.get("playlistVideoRenderer")
            if isinstance(pv, dict):
                vid = str(pv.get("videoId") or "").strip()
                set_id = str(pv.get("setVideoId") or "").strip() or None
                dedupe = set_id or vid
                if vid and dedupe not in seen:
                    seen.add(dedupe)
                    title = _extract_text(pv.get("title")) or "Unknown Title"
                    artist = _extract_text(pv.get("shortBylineText")) or "YouTube"
                    dur_text = _extract_text(pv.get("lengthText")) or "00:00"
                    song = Song(
                        id=vid,
                        title=title,
                        artist=artist,
                        duration=dur_text,
                        duration_seconds=_parse_clock(dur_text),
                        thumbnail_url=f"https://i.ytimg.com/vi/{vid}/hqdefault.jpg",
                    )
                    entries.append(YouTubePlaylistEntry(song=song, set_video_id=set_id))
                return
            for v in el.values():
                walk(v)
        elif isinstance(el, list):
            for item in el:
                walk(item)

    walk(root)
    return entries


class YouTubeAccountService:
    """Authenticated Innertube client for YouTube profile, personalized recommendations, and playlists."""

    def __init__(self, auth_manager: YouTubeAuthManager) -> None:
        self.auth = auth_manager

    def ensure_session_config(self, cookie_override: Optional[str] = None) -> None:
        if self.auth.session.api_key and not cookie_override:
            return
        headers = {
            "User-Agent": DESKTOP_UA,
            "Accept-Language": "id-ID,id;q=0.9,en-US;q=0.8",
        }
        cookie = cookie_override or self.auth.session.cookies
        if cookie:
            headers["Cookie"] = cookie
        with httpx.Client(headers=headers, timeout=12.0, follow_redirects=True) as client:
            resp = client.get("https://www.youtube.com/")
            if resp.status_code == 200:
                cfg = parse_innertube_config(resp.text)
                if cfg["api_key"]:
                    self.auth.session.api_key = cfg["api_key"]
                self.auth.session.client_version = cfg["client_version"]
                if cfg["visitor_data"]:
                    self.auth.session.visitor_data = cfg["visitor_data"]
                self.auth.session.auth_user = cfg["auth_user"]
                self.auth.session.delegated_session_id = cfg["delegated_session_id"]
                if not cookie_override:
                    self.auth.save()

    def _post_innertube(
        self,
        endpoint: str,
        body_extra: Dict[str, Any],
        music: bool = False,
        cookie_override: Optional[str] = None,
    ) -> dict:
        self.ensure_session_config(cookie_override=cookie_override)
        api_key = self.auth.session.api_key
        if not api_key:
            raise RuntimeError("Konfigurasi sesi YouTube tidak tersedia.")

        origin = "https://music.youtube.com" if music else "https://www.youtube.com"
        client_name = "WEB_REMIX" if music else "WEB"
        client_ver = MUSIC_CLIENT_VERSION if music else (self.auth.session.client_version or DEFAULT_CLIENT_VERSION)
        client_id = "67" if music else "1"

        payload: Dict[str, Any] = {
            "context": {
                "client": {
                    "clientName": client_name,
                    "clientVersion": client_ver,
                    "hl": "id",
                    "gl": "ID",
                },
                "user": {"lockedSafetyMode": False},
            },
            **body_extra,
        }
        if self.auth.session.visitor_data:
            payload["context"]["client"]["visitorData"] = self.auth.session.visitor_data
        if self.auth.session.delegated_session_id:
            payload["context"]["user"]["onBehalfOfUser"] = self.auth.session.delegated_session_id

        headers = {
            "User-Agent": DESKTOP_UA,
            "Content-Type": "application/json",
            "Accept-Language": "id-ID,id;q=0.9,en-US;q=0.8",
            "X-YouTube-Client-Name": client_id,
            "X-YouTube-Client-Version": client_ver,
            **self.auth.build_auth_headers(origin=origin, cookie_override=cookie_override),
        }

        url = f"{origin}/youtubei/v1/{endpoint}?key={api_key}&prettyPrint=false"
        with httpx.Client(timeout=18.0) as client:
            resp = client.post(url, json=payload, headers=headers)
            resp.raise_for_status()
            return resp.json()

    def verify_and_save_login(self, cookie_header: str) -> Tuple[str, str, str]:
        if not has_required_youtube_auth_cookies(cookie_header):
            raise RuntimeError("Cookie sesi YouTube tidak lengkap. Coba masuk ulang.")
        self.auth.session.cookies = cookie_header
        self.ensure_session_config(cookie_override=cookie_header)
        data = self._post_innertube("account/account_menu", {}, cookie_override=cookie_header)
        prof = parse_account_profile_json(data)
        if not prof:
            raise RuntimeError("Gagal membaca profil akun YouTube.")
        name, handle, email = prof
        self.auth.session.account_name = name
        self.auth.session.account_handle = handle
        self.auth.session.account_email = email
        self.auth.save()
        return name, handle, email

    def fetch_personalized_recommendations(self, music_only: bool = True) -> YouTubeFeedResult:
        if not self.auth.is_logged_in:
            raise RuntimeError("Belum masuk ke akun YouTube.")
        if music_only:
            try:
                music_json = self._post_innertube("browse", {"browseId": "FEmusic_home"}, music=True)
                songs = parse_songs_recursively(music_json, max_items=60)
                if songs:
                    return YouTubeFeedResult(songs=songs, is_personalized=True, is_music_only=True, feed_source="youtube_music")
            except Exception as exc:
                logger.debug("FEmusic_home failed, falling back to music chip: %s", exc)

            home_json = self._post_innertube("browse", {"browseId": "FEwhat_to_watch"}, music=False)
            chip_tok = extract_music_chip_token(home_json)
            if chip_tok:
                chip_json = self._post_innertube("browse", {"continuation": chip_tok}, music=False)
                songs = parse_songs_recursively(chip_json, max_items=60)
                if songs:
                    return YouTubeFeedResult(songs=songs, is_personalized=True, is_music_only=True, feed_source="youtube_music_chip")
            raise RuntimeError("Rekomendasi musik pribadi belum tersedia.")

        home_json = self._post_innertube("browse", {"browseId": "FEwhat_to_watch"}, music=False)
        songs = parse_songs_recursively(home_json, max_items=60)
        return YouTubeFeedResult(songs=songs, is_personalized=True, is_music_only=False, feed_source="youtube_home")

    def fetch_library_playlists(self) -> List[YouTubePlaylistInfo]:
        if not self.auth.is_logged_in:
            raise RuntimeError("Silakan masuk ke akun YouTube terlebih dahulu.")
        merged: List[YouTubePlaylistInfo] = []
        seen: set[str] = set()
        for browse_id, use_music in [("FEmusic_liked_playlists", True), ("FEplaylist_aggregation", False)]:
            try:
                data = self._post_innertube("browse", {"browseId": browse_id}, music=use_music)
                for pl in parse_playlists_json(data):
                    if pl.id not in seen:
                        seen.add(pl.id)
                        merged.append(pl)
            except Exception:
                pass

        for sys_id, sys_title in [("WL", "Tonton Nanti"), ("LL", "Video yang Disukai")]:
            if sys_id not in seen:
                seen.add(sys_id)
                merged.insert(0, YouTubePlaylistInfo(id=sys_id, title=sys_title, video_count_text="Daftar YouTube", is_system=True))
        return merged

    def fetch_playlist_songs(self, playlist_id: str) -> List[YouTubePlaylistEntry]:
        clean_id = normalize_playlist_id(playlist_id)
        data = self._post_innertube("browse", {"browseId": f"VL{clean_id}"})
        return parse_playlist_detail_json(data)

    def create_playlist(self, title: str, privacy: str = "PRIVATE", video_ids: Optional[List[str]] = None) -> str:
        clean = title.strip()
        if not clean:
            raise ValueError("Nama playlist tidak boleh kosong.")
        body: Dict[str, Any] = {
            "title": clean,
            "privacyStatus": sanitize_privacy_status(privacy),
        }
        if video_ids:
            body["videoIds"] = list(video_ids)
        res = self._post_innertube("playlist/create", body)
        pid = res.get("playlistId")
        if not pid:
            raise RuntimeError("Playlist gagal dibuat di YouTube.")
        return str(pid)

    def rename_playlist(self, playlist_id: str, new_title: str, privacy: Optional[str] = None) -> None:
        clean_id = normalize_playlist_id(playlist_id)
        actions = [{"action": "ACTION_SET_PLAYLIST_NAME", "playlistName": new_title.strip()}]
        if privacy:
            actions.append({"action": "ACTION_SET_PLAYLIST_PRIVACY", "playlistPrivacy": sanitize_privacy_status(privacy)})
        self._post_innertube("browse/edit_playlist", {"playlistId": clean_id, "actions": actions})

    def delete_playlist(self, playlist_id: str) -> None:
        clean_id = normalize_playlist_id(playlist_id)
        if clean_id in ("WL", "LL"):
            raise ValueError("Playlist sistem YouTube tidak dapat dihapus.")
        self._post_innertube("playlist/delete", {"playlistId": clean_id})

    def add_video_to_playlist(self, playlist_id: str, video_id: str) -> None:
        clean_id = normalize_playlist_id(playlist_id)
        clean_vid = video_id.strip()
        if not clean_vid or clean_vid.startswith("local_"):
            raise ValueError("Hanya lagu YouTube yang dapat ditambahkan ke playlist YouTube.")
        self._post_innertube(
            "browse/edit_playlist",
            {
                "playlistId": clean_id,
                "actions": [{"action": "ACTION_ADD_VIDEO", "addedVideoId": clean_vid}],
            },
        )

    def remove_video_from_playlist(
        self, playlist_id: str, video_id: str, set_video_id: Optional[str] = None
    ) -> None:
        clean_id = normalize_playlist_id(playlist_id)
        action = (
            {"action": "ACTION_REMOVE_VIDEO", "setVideoId": set_video_id}
            if set_video_id
            else {"action": "ACTION_REMOVE_VIDEO_BY_VIDEO_ID", "removedVideoId": video_id.strip()}
        )
        self._post_innertube("browse/edit_playlist", {"playlistId": clean_id, "actions": [action]})
