from __future__ import annotations

import concurrent.futures
import logging
import os
import re
import threading
from pathlib import Path
from typing import Callable, Dict, List, Optional, Protocol, Tuple

import httpx

logger = logging.getLogger("kiffly.cache_manager")

MAX_CACHE_BYTES = 150 * 1024 * 1024
MIN_VALID_CACHE_BYTES = 16_384
DEFAULT_CHUNK_BYTES = 1024 * 1024  # 1 MB per HTTP Range request
DEFAULT_PARALLEL_WORKERS = 2
CONTENT_RANGE_RE = re.compile(r"bytes\s+(\d+)-(\d+)/(\d+|\*)")


class StreamLike(Protocol):
    video_id: str
    url: str
    user_agent: str
    ext: str
    http_headers: Dict[str, str]


def parse_total_from_content_range(header_value: Optional[str]) -> Optional[int]:
    """Extracts total byte length from an HTTP Content-Range header, if present."""
    if not header_value:
        return None
    match = CONTENT_RANGE_RE.search(header_value)
    if not match:
        return None
    total_raw = match.group(3)
    if total_raw == "*":
        return None
    try:
        return int(total_raw)
    except ValueError:
        return None


class AudioCacheManager:
    """Fast parallel HTTP Range audio cache manager that reuses resolved stream URLs without yt-dlp overhead."""

    def __init__(
        self,
        cache_dir: Path,
        resolve_fn: Optional[Callable[[str, bool], Optional[StreamLike]]] = None,
        max_cache_bytes: int = MAX_CACHE_BYTES,
        chunk_bytes: int = DEFAULT_CHUNK_BYTES,
        parallel_workers: int = DEFAULT_PARALLEL_WORKERS,
    ) -> None:
        self.cache_dir = Path(cache_dir)
        self.cache_dir.mkdir(parents=True, exist_ok=True)
        self._resolve_fn = resolve_fn
        self.max_cache_bytes = max_cache_bytes
        self.chunk_bytes = max(65_536, int(chunk_bytes))
        self.parallel_workers = max(1, min(6, int(parallel_workers)))
        self._lock = threading.RLock()
        self._active_downloads: Dict[str, concurrent.futures.Future] = {}
        self._executor = concurrent.futures.ThreadPoolExecutor(
            max_workers=1, thread_name_prefix="audio_cache"
        )
        self._stop_event = threading.Event()

    def get_cached_file(self, video_id: str) -> Optional[Path]:
        if not video_id or video_id.startswith("local_"):
            return None
        for ext in ("m4a", "webm", "opus", "mp4"):
            path = self.cache_dir / f"{video_id}.{ext}"
            if path.exists() and path.stat().st_size > MIN_VALID_CACHE_BYTES:
                return path
        return None

    def ensure_cached_async(
        self,
        video_id: str,
        stream: Optional[StreamLike] = None,
    ) -> Optional[concurrent.futures.Future]:
        if self._stop_event.is_set():
            return None
        if not video_id or video_id.startswith("local_"):
            return None
        if self.get_cached_file(video_id) is not None:
            return None
        with self._lock:
            existing = self._active_downloads.get(video_id)
            if existing and not existing.done():
                return existing
            try:
                fut = self._executor.submit(self.download_blocking, video_id, stream)
                self._active_downloads[video_id] = fut
                return fut
            except RuntimeError:
                return None

    def download_blocking(
        self,
        video_id: str,
        stream: Optional[StreamLike] = None,
    ) -> Optional[Path]:
        try:
            existing = self.get_cached_file(video_id)
            if existing is not None:
                return existing
            if self._stop_event.is_set():
                return None

            current_stream = stream
            if current_stream is None and self._resolve_fn is not None:
                current_stream = self._resolve_fn(video_id, False)
            if current_stream is None or not current_stream.url:
                return None

            ok = self._download_stream_to_cache(current_stream)
            if not ok and self._resolve_fn is not None and not self._stop_event.is_set():
                refreshed = self._resolve_fn(video_id, True)
                if refreshed is not None and refreshed.url:
                    self._download_stream_to_cache(refreshed)

            cached = self.get_cached_file(video_id)
            if cached is not None:
                self.enforce_cache_limit()
            return cached
        except Exception as exc:
            logger.warning("CacheManager download failed for %s: %s", video_id, exc)
            return None
        finally:
            with self._lock:
                self._active_downloads.pop(video_id, None)

    def _download_stream_to_cache(self, stream: StreamLike) -> bool:
        self.cache_dir.mkdir(parents=True, exist_ok=True)
        ext = (stream.ext or "m4a").lstrip(".").lower()
        if ext not in ("m4a", "webm", "opus", "mp4"):
            ext = "m4a"
        final_path = self.cache_dir / f"{stream.video_id}.{ext}"
        part_path = self.cache_dir / f"{stream.video_id}.{ext}.part"

        headers = dict(getattr(stream, "http_headers", None) or {})
        if stream.user_agent and "User-Agent" not in headers:
            headers["User-Agent"] = stream.user_agent

        part_path.unlink(missing_ok=True)

        try:
            # First chunk probe & initial data fetch
            first_end = self.chunk_bytes - 1
            first_bytes: Optional[bytes] = None
            total_bytes: Optional[int] = None
            range_supported = False

            with httpx.Client(headers=headers, timeout=15.0, follow_redirects=True) as client:
                with client.stream(
                    "GET", stream.url, headers={"Range": f"bytes=0-{first_end}"}
                ) as resp:
                    if resp.status_code in (403, 404, 410):
                        logger.warning("CacheManager HTTP %s for %s", resp.status_code, stream.video_id)
                        return False
                    if resp.status_code == 200:
                        cl = resp.headers.get("Content-Length")
                        if cl and cl.isdigit():
                            total_bytes = int(cl)
                        with open(part_path, "wb") as out:
                            downloaded = 0
                            for data in resp.iter_bytes(chunk_size=65_536):
                                if self._stop_event.is_set():
                                    part_path.unlink(missing_ok=True)
                                    return False
                                if data:
                                    out.write(data)
                                    downloaded += len(data)
                        if (
                            part_path.exists()
                            and part_path.stat().st_size > MIN_VALID_CACHE_BYTES
                            and (total_bytes is None or downloaded >= total_bytes)
                        ):
                            os.replace(part_path, final_path)
                            return True
                        part_path.unlink(missing_ok=True)
                        return False

                    if resp.status_code != 206:
                        return False

                    range_supported = True
                    total_bytes = parse_total_from_content_range(resp.headers.get("Content-Range"))
                    buf = bytearray()
                    for data in resp.iter_bytes(chunk_size=65_536):
                        if self._stop_event.is_set():
                            return False
                        if data:
                            buf.extend(data)
                    first_bytes = bytes(buf)

            if not range_supported or first_bytes is None:
                return False

            if total_bytes is not None and len(first_bytes) >= total_bytes:
                with open(part_path, "wb") as out:
                    out.write(first_bytes)
                if part_path.stat().st_size > MIN_VALID_CACHE_BYTES:
                    os.replace(part_path, final_path)
                    return True
                part_path.unlink(missing_ok=True)
                return False

            if total_bytes is not None:
                return self._download_parallel_ranges(
                    stream=stream,
                    headers=headers,
                    part_path=part_path,
                    final_path=final_path,
                    first_bytes=first_bytes,
                    total_bytes=total_bytes,
                )

            return self._download_sequential_ranges(
                stream=stream,
                headers=headers,
                part_path=part_path,
                final_path=final_path,
                first_bytes=first_bytes,
            )
        except Exception as exc:
            logger.warning("CacheManager stream write error for %s: %s", stream.video_id, exc)
            part_path.unlink(missing_ok=True)
            return False

    def _download_parallel_ranges(
        self,
        stream: StreamLike,
        headers: Dict[str, str],
        part_path: Path,
        final_path: Path,
        first_bytes: bytes,
        total_bytes: int,
    ) -> bool:
        ranges: List[Tuple[int, int]] = [
            (s, min(s + self.chunk_bytes - 1, total_bytes - 1))
            for s in range(len(first_bytes), total_bytes, self.chunk_bytes)
        ]
        write_lock = threading.Lock()
        bytes_written = len(first_bytes)
        failed = False

        with open(part_path, "wb+") as out:
            out.truncate(total_bytes)
            out.seek(0)
            out.write(first_bytes)

            if ranges:
                local_tls = threading.local()
                clients: List[httpx.Client] = []
                clients_lock = threading.Lock()

                def _get_client() -> httpx.Client:
                    c = getattr(local_tls, "client", None)
                    if c is None:
                        c = httpx.Client(headers=headers, timeout=15.0, follow_redirects=True)
                        local_tls.client = c
                        with clients_lock:
                            clients.append(c)
                    return c

                def _fetch_chunk(rng: Tuple[int, int]) -> int:
                    start, end = rng
                    expected = end - start + 1
                    client = _get_client()
                    for attempt in range(3):
                        if self._stop_event.is_set():
                            raise RuntimeError("cancelled")
                        try:
                            resp = client.get(stream.url, headers={"Range": f"bytes={start}-{end}"})
                            if resp.status_code in (403, 404, 410):
                                raise RuntimeError(f"HTTP {resp.status_code}")
                            if resp.status_code in (200, 206) and len(resp.content) == expected:
                                with write_lock:
                                    out.seek(start)
                                    out.write(resp.content)
                                return expected
                        except RuntimeError:
                            raise
                        except Exception as exc:
                            if attempt == 2:
                                raise RuntimeError(f"chunk {start}-{end} failed: {exc}") from exc
                    raise RuntimeError(f"chunk {start}-{end} incomplete")

                try:
                    workers = min(self.parallel_workers, len(ranges))
                    with concurrent.futures.ThreadPoolExecutor(
                        max_workers=workers, thread_name_prefix="range_dl"
                    ) as pool:
                        futs = [pool.submit(_fetch_chunk, rng) for rng in ranges]
                        for fut in concurrent.futures.as_completed(futs):
                            if self._stop_event.is_set():
                                raise RuntimeError("cancelled")
                            bytes_written += fut.result()
                except Exception as exc:
                    logger.warning("CacheManager parallel failed for %s: %s", stream.video_id, exc)
                    failed = True
                finally:
                    for c in clients:
                        try:
                            c.close()
                        except Exception:
                            pass

        if (
            not failed
            and not self._stop_event.is_set()
            and part_path.exists()
            and bytes_written >= total_bytes
            and part_path.stat().st_size > MIN_VALID_CACHE_BYTES
        ):
            os.replace(part_path, final_path)
            return True

        part_path.unlink(missing_ok=True)
        return False

    def _download_sequential_ranges(
        self,
        stream: StreamLike,
        headers: Dict[str, str],
        part_path: Path,
        final_path: Path,
        first_bytes: bytes,
    ) -> bool:
        downloaded = len(first_bytes)
        total_bytes: Optional[int] = None
        with httpx.Client(headers=headers, timeout=15.0, follow_redirects=True) as client:
            with open(part_path, "wb") as out:
                out.write(first_bytes)
                while not self._stop_event.is_set():
                    end = downloaded + self.chunk_bytes - 1
                    chunk_ok = False
                    for _attempt in range(3):
                        if self._stop_event.is_set():
                            return False
                        try:
                            with client.stream(
                                "GET", stream.url, headers={"Range": f"bytes={downloaded}-{end}"}
                            ) as resp:
                                if resp.status_code == 416 and downloaded > 0:
                                    total_bytes = downloaded
                                    chunk_ok = True
                                    break
                                if resp.status_code == 206:
                                    if total_bytes is None:
                                        total_bytes = parse_total_from_content_range(
                                            resp.headers.get("Content-Range")
                                        )
                                    chunk_len = 0
                                    for data in resp.iter_bytes(chunk_size=65_536):
                                        if self._stop_event.is_set():
                                            return False
                                        if data:
                                            out.write(data)
                                            chunk_len += len(data)
                                    downloaded += chunk_len
                                    if chunk_len == 0:
                                        total_bytes = downloaded
                                    chunk_ok = True
                                    break
                                if resp.status_code in (403, 404, 410):
                                    part_path.unlink(missing_ok=True)
                                    return False
                        except Exception:
                            pass
                    if not chunk_ok:
                        part_path.unlink(missing_ok=True)
                        return False
                    if total_bytes is not None and downloaded >= total_bytes:
                        break

        if not self._stop_event.is_set() and part_path.exists() and part_path.stat().st_size > MIN_VALID_CACHE_BYTES:
            os.replace(part_path, final_path)
            return True
        part_path.unlink(missing_ok=True)
        return False

    def enforce_cache_limit(self) -> None:
        files = [
            f
            for f in self.cache_dir.iterdir()
            if f.is_file() and not f.name.endswith(".part")
        ]
        total = sum(f.stat().st_size for f in files)
        if total <= self.max_cache_bytes:
            return
        files.sort(key=lambda p: p.stat().st_mtime)
        for f in files:
            if total <= self.max_cache_bytes:
                break
            sz = f.stat().st_size
            try:
                f.unlink()
                total -= sz
            except OSError:
                pass

    def get_cache_stats(self) -> Tuple[int, int]:
        """Returns (file_count, total_bytes) of files inside cache_dir."""
        if not self.cache_dir.exists():
            return (0, 0)
        count = 0
        total = 0
        for item in self.cache_dir.iterdir():
            if item.is_file():
                count += 1
                try:
                    total += item.stat().st_size
                except OSError:
                    pass
        return (count, total)

    def clear_cache(self) -> Tuple[int, int]:
        """Removes cached audio files and returns (deleted_count, freed_bytes)."""
        if not self.cache_dir.exists():
            return (0, 0)
        deleted = 0
        freed = 0
        for item in list(self.cache_dir.iterdir()):
            if not item.is_file():
                continue
            try:
                sz = item.stat().st_size
                item.unlink()
                deleted += 1
                freed += sz
            except OSError:
                pass
        return (deleted, freed)

    def shutdown(self, wait: bool = False) -> None:
        self._stop_event.set()
        try:
            self._executor.shutdown(wait=wait, cancel_futures=True)
        except Exception:
            pass
