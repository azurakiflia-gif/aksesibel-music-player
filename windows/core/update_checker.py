from __future__ import annotations

import re
from dataclasses import dataclass
from pathlib import Path
from typing import Callable, List, Optional

import httpx

APP_VERSION_WINDOWS = "1.0.2"
GITHUB_RELEASES_API = "https://api.github.com/repos/azurakiflia-gif/aksesibel-music-player/releases?per_page=15"
WINDOWS_TAG_PREFIX = "win-v"


@dataclass(frozen=True)
class WindowsUpdateInfo:
    version_name: str
    release_name: str
    bullets: List[str]
    download_url: str
    filename: str
    size_bytes: int
    is_mandatory: bool = True


def _parse_ver_parts(ver: str) -> List[int]:
    clean = re.sub(r"^(win-)?v", "", (ver or "").strip(), flags=re.IGNORECASE)
    base = clean.split("-", 1)[0]
    parts: List[int] = []
    for tok in base.split("."):
        if tok.isdigit():
            parts.append(int(tok))
    return parts


def is_newer_version(remote: str, current: str) -> bool:
    r_parts = _parse_ver_parts(remote)
    c_parts = _parse_ver_parts(current)
    if not r_parts or not c_parts:
        return remote.strip() != current.strip()
    max_len = max(len(r_parts), len(c_parts))
    for i in range(max_len):
        rv = r_parts[i] if i < len(r_parts) else 0
        cv = c_parts[i] if i < len(c_parts) else 0
        if rv > cv:
            return True
        if rv < cv:
            return False
    return False


def is_mandatory_windows_update(release_notes: str, current_version: str, remote_version: str) -> bool:
    if not is_newer_version(remote_version, current_version):
        return False
    notes = release_notes or ""
    if re.search(r"\[(OPSIONAL|OPTIONAL)\]", notes, flags=re.IGNORECASE):
        return False
    m = re.search(r"\[?MIN_VERSION\s*[:=]\s*(?:win-)?v?([0-9]+(?:\.[0-9]+)*)\]?", notes, flags=re.IGNORECASE)
    if m:
        return is_newer_version(m.group(1), current_version)
    return True


def parse_windows_changelog_bullets(raw_body: str) -> List[str]:
    if not raw_body:
        return []
    marker = re.compile(
        r"\[(?:WAJIB|MANDATORY|OPSIONAL|OPTIONAL)\]|\[?MIN_VERSION\s*[:=]\s*(?:win-)?v?[0-9]+(?:\.[0-9]+)*\]?",
        flags=re.IGNORECASE,
    )
    out: List[str] = []
    for line in raw_body.splitlines():
        clean = marker.sub("", line.strip())
        clean = re.sub(r"^[-*•]+\s*", "", clean)
        clean = re.sub(r"^#+\s*", "", clean)
        clean = clean.replace("**", "").replace("`", "").strip()
        if (
            clean
            and not clean.startswith("http://")
            and not clean.startswith("https://")
            and not clean.lower().startswith("pembaruan ")
        ):
            out.append(clean)
    return out


def find_windows_asset(assets: list) -> Optional[tuple[str, str, int]]:
    for asset in assets or []:
        if not isinstance(asset, dict):
            continue
        name = str(asset.get("name") or "")
        url = str(asset.get("browser_download_url") or "")
        size = int(asset.get("size") or 0)
        if url and (name.lower().endswith(".exe") or name.lower().endswith(".zip")):
            return name, url, size
    return None


def check_latest_windows_release(current_version: str = APP_VERSION_WINDOWS) -> Optional[WindowsUpdateInfo]:
    """Checks GitHub Releases ONLY for tags starting with `win-v` so Android releases never collide."""
    with httpx.Client(timeout=12.0, follow_redirects=True) as client:
        resp = client.get(
            GITHUB_RELEASES_API,
            headers={
                "Accept": "application/vnd.github+json",
                "User-Agent": "AksesibelMusicPlayer-Windows",
            },
        )
        resp.raise_for_status()
        releases = resp.json()

    if not isinstance(releases, list):
        return None

    for rel in releases:
        if not isinstance(rel, dict):
            continue
        if rel.get("draft") or rel.get("prerelease"):
            continue
        tag = str(rel.get("tag_name") or "").strip()
        if not tag.lower().startswith(WINDOWS_TAG_PREFIX):
            continue
        remote_ver = tag[len(WINDOWS_TAG_PREFIX):].strip()
        if not is_newer_version(remote_ver, current_version):
            continue
        asset = find_windows_asset(rel.get("assets") or [])
        if not asset:
            continue
        filename, url, size = asset
        notes = str(rel.get("body") or "")
        return WindowsUpdateInfo(
            version_name=remote_ver,
            release_name=str(rel.get("name") or f"Versi Windows {remote_ver}"),
            bullets=parse_windows_changelog_bullets(notes),
            download_url=url,
            filename=filename,
            size_bytes=size,
            is_mandatory=is_mandatory_windows_update(notes, current_version, remote_ver),
        )
    return None


def download_windows_installer(
    info: WindowsUpdateInfo,
    dest_dir: Path,
    on_progress: Optional[Callable[[int], None]] = None,
) -> Path:
    dest_dir.mkdir(parents=True, exist_ok=True)
    target = dest_dir / info.filename
    tmp = target.with_suffix(target.suffix + ".part")
    with httpx.Client(timeout=httpx.Timeout(180.0, connect=20.0), follow_redirects=True) as client:
        with client.stream("GET", info.download_url, headers={"User-Agent": "AksesibelMusicPlayer-Windows"}) as resp:
            resp.raise_for_status()
            total = int(resp.headers.get("Content-Length") or info.size_bytes or 0)
            dl = 0
            with tmp.open("wb") as out:
                for chunk in resp.iter_bytes(chunk_size=32_768):
                    out.write(chunk)
                    dl += len(chunk)
                    if on_progress and total > 0:
                        on_progress(min(100, int((dl / total) * 100)))
    if target.exists():
        target.unlink()
    tmp.rename(target)
    return target
