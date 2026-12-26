from __future__ import annotations

import hashlib
import json
import os
import subprocess
import sys
import threading
import time
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Dict, Optional

from windows.core.config import default_app_data_dir

AUTH_COOKIE_KEYS = ("SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID")


def extract_cookie_value(cookie_header: str, name: str) -> Optional[str]:
    if not cookie_header:
        return None
    for pair in cookie_header.split(";"):
        if "=" not in pair:
            continue
        k, v = pair.split("=", 1)
        if k.strip() == name:
            val = v.strip()
            if val:
                return val
    return None


def has_required_youtube_auth_cookies(cookie_header: str) -> bool:
    if not cookie_header:
        return False
    return any(extract_cookie_value(cookie_header, k) is not None for k in AUTH_COOKIE_KEYS)


def generate_sapisid_hash(
    sapi_sid: str,
    origin: str = "https://www.youtube.com",
    timestamp_seconds: Optional[int] = None,
) -> str:
    ts = int(time.time()) if timestamp_seconds is None else int(timestamp_seconds)
    raw = f"{ts} {sapi_sid} {origin}".encode("utf-8")
    digest = hashlib.sha1(raw).hexdigest()
    return f"{ts}_{digest}"


def build_authorization_header(
    cookie_header: str,
    origin: str = "https://www.youtube.com",
    timestamp_seconds: Optional[int] = None,
) -> Optional[str]:
    sapi_sid = (
        extract_cookie_value(cookie_header, "SAPISID")
        or extract_cookie_value(cookie_header, "__Secure-3PAPISID")
        or extract_cookie_value(cookie_header, "__Secure-1PAPISID")
    )
    if not sapi_sid:
        return None
    ts = int(time.time()) if timestamp_seconds is None else int(timestamp_seconds)
    parts = [f"SAPISIDHASH {generate_sapisid_hash(sapi_sid, origin, ts)}"]
    sid1p = extract_cookie_value(cookie_header, "__Secure-1PAPISID")
    if sid1p:
        parts.append(f"SAPISID1PHASH {generate_sapisid_hash(sid1p, origin, ts)}")
    sid3p = extract_cookie_value(cookie_header, "__Secure-3PAPISID")
    if sid3p:
        parts.append(f"SAPISID3PHASH {generate_sapisid_hash(sid3p, origin, ts)}")
    return " ".join(parts)


def merge_cookie_headers(*headers: Optional[str]) -> str:
    merged: Dict[str, str] = {}
    for h in headers:
        if not h:
            continue
        for part in h.split(";"):
            if "=" not in part:
                continue
            k, v = part.split("=", 1)
            k_clean, v_clean = k.strip(), v.strip()
            if k_clean and v_clean:
                merged[k_clean] = v_clean
    return "; ".join(f"{k}={v}" for k, v in merged.items())


def sanitize_privacy_status(raw: Optional[str]) -> str:
    up = (raw or "").strip().upper()
    if up in ("PUBLIC", "PUBLIK"):
        return "PUBLIC"
    if up in ("UNLISTED", "TIDAK PUBLIK", "TIDAK_PUBLIK"):
        return "UNLISTED"
    return "PRIVATE"


def privacy_status_label(status: str) -> str:
    up = (status or "").upper()
    if up == "PUBLIC":
        return "Publik"
    if up == "UNLISTED":
        return "Tidak Publik"
    return "Pribadi"


def normalize_playlist_id(raw_id: str) -> str:
    trimmed = (raw_id or "").strip()
    if trimmed.startswith("VL") and len(trimmed) > 2:
        return trimmed[2:]
    return trimmed


@dataclass
class YouTubeSession:
    cookies: str = ""
    account_name: str = ""
    account_handle: str = ""
    account_email: str = ""
    api_key: str = ""
    client_version: str = "2.20241201.00.00"
    visitor_data: str = ""
    auth_user: str = "0"
    delegated_session_id: str = ""

    @property
    def is_logged_in(self) -> bool:
        return has_required_youtube_auth_cookies(self.cookies)


class YouTubeAuthManager:
    """Manages local YouTube cookies & authenticated Innertube headers without storing passwords."""

    def __init__(self, data_dir: Optional[Path] = None) -> None:
        base = Path(data_dir) if data_dir else default_app_data_dir()
        base.mkdir(parents=True, exist_ok=True)
        self.session_path = base / "yt_session.json"
        self._lock = threading.RLock()
        self.session = self._load()

    def _load(self) -> YouTubeSession:
        if not self.session_path.exists():
            return YouTubeSession()
        try:
            raw = json.loads(self.session_path.read_text(encoding="utf-8"))
            allowed = YouTubeSession().__dict__.keys()
            filtered = {k: v for k, v in raw.items() if k in allowed}
            return YouTubeSession(**filtered)
        except Exception:
            return YouTubeSession()

    def save(self, session: Optional[YouTubeSession] = None) -> None:
        with self._lock:
            if session is not None:
                self.session = session
            self.session_path.write_text(
                json.dumps(asdict(self.session), indent=2, ensure_ascii=False),
                encoding="utf-8",
            )

    def logout(self) -> None:
        with self._lock:
            self.session = YouTubeSession()
            self.session_path.unlink(missing_ok=True)

    @property
    def is_logged_in(self) -> bool:
        with self._lock:
            return self.session.is_logged_in

    def build_auth_headers(
        self,
        origin: str = "https://www.youtube.com",
        cookie_override: Optional[str] = None,
    ) -> Dict[str, str]:
        with self._lock:
            cookie = cookie_override or self.session.cookies
            auth_user = self.session.auth_user or "0"
        headers: Dict[str, str] = {
            "Origin": origin,
            "Referer": f"{origin}/",
            "X-Origin": origin,
            "X-Goog-AuthUser": auth_user,
        }
        if cookie:
            headers["Cookie"] = cookie
            auth = build_authorization_header(cookie, origin=origin)
            if auth:
                headers["Authorization"] = auth
        return headers


def run_webview_login_dialog() -> int:
    """Entrypoint run in subprocess (`--login-webview`) using Edge WebView2 to capture YouTube cookies."""
    import webview

    result_holder = {"cookies": ""}
    login_url = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https://www.youtube.com"
    window = webview.create_window(
        "Masuk Akun YouTube - Aksesibel Music Player",
        login_url,
        width=540,
        height=720,
    )

    def poll_cookies() -> None:
        while True:
            time.sleep(1.5)
            try:
                cur_url = window.get_current_url() or ""
                raw_cookies = window.get_cookies() or []
                pairs = []
                for c in raw_cookies:
                    # SimpleCookie or dict
                    if hasattr(c, "items"):
                        for k, morsel in c.items():
                            val = morsel.value if hasattr(morsel, "value") else str(morsel)
                            pairs.append(f"{k}={val}")
                header = merge_cookie_headers("; ".join(pairs))
                if "youtube.com" in cur_url and has_required_youtube_auth_cookies(header):
                    result_holder["cookies"] = header
                    window.destroy()
                    return
            except Exception:
                return

    webview.start(poll_cookies)
    if result_holder["cookies"]:
        print("KIFFLY_COOKIES:" + result_holder["cookies"], flush=True)
        return 0
    return 1


def launch_webview_login_subprocess(timeout_seconds: int = 240) -> Optional[str]:
    """Launches the WebView2 login window in an isolated process and returns extracted cookie header."""
    if getattr(sys, "frozen", False):
        cmd = [sys.executable, "--login-webview"]
    else:
        main_script = str(Path(__file__).resolve().parents[1] / "main.py")
        cmd = [sys.executable, main_script, "--login-webview"]

    proc = subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        timeout=timeout_seconds,
    )
    for line in proc.stdout.splitlines():
        if line.startswith("KIFFLY_COOKIES:"):
            cookie = line.split(":", 1)[1].strip()
            if has_required_youtube_auth_cookies(cookie):
                return cookie
    return None
