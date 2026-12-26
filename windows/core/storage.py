from __future__ import annotations

import sqlite3
import threading
import time
from pathlib import Path
from typing import List, Optional

from windows.core.config import default_app_data_dir
from windows.core.models import PlaylistSummary, Song

MAX_SEARCH_HISTORY_ITEMS = 15


class LocalStorage:
    """Thread-safe SQLite storage for search history, playback history, and local playlists."""

    def __init__(self, db_path: Optional[Path] = None) -> None:
        if db_path is None:
            data_dir = default_app_data_dir()
            data_dir.mkdir(parents=True, exist_ok=True)
            self.db_path = data_dir / "kiffly_windows.db"
        else:
            self.db_path = Path(db_path)
            self.db_path.parent.mkdir(parents=True, exist_ok=True)

        self._lock = threading.RLock()
        self._last_ts = 0
        self._conn = sqlite3.connect(str(self.db_path), check_same_thread=False)
        self._conn.row_factory = sqlite3.Row
        self._init_schema()

    def _next_timestamp(self) -> int:
        now = time.time_ns()
        if now <= self._last_ts:
            now = self._last_ts + 1
        self._last_ts = now
        return now

    def _init_schema(self) -> None:
        with self._lock:
            cur = self._conn.cursor()
            cur.executescript(
                """
                PRAGMA foreign_keys = ON;

                CREATE TABLE IF NOT EXISTS search_history (
                    query_norm TEXT PRIMARY KEY,
                    query TEXT NOT NULL,
                    searched_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS playback_history (
                    song_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    artist TEXT NOT NULL,
                    duration TEXT NOT NULL,
                    duration_seconds INTEGER NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    local_file_path TEXT,
                    is_downloaded INTEGER NOT NULL DEFAULT 0,
                    channel_id TEXT NOT NULL DEFAULT '',
                    played_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS playlists (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    created_at INTEGER NOT NULL
                );

                CREATE TABLE IF NOT EXISTS playlist_songs (
                    playlist_id INTEGER NOT NULL,
                    song_id TEXT NOT NULL,
                    title TEXT NOT NULL,
                    artist TEXT NOT NULL,
                    duration TEXT NOT NULL,
                    duration_seconds INTEGER NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    local_file_path TEXT,
                    is_downloaded INTEGER NOT NULL DEFAULT 0,
                    channel_id TEXT NOT NULL DEFAULT '',
                    added_at INTEGER NOT NULL,
                    PRIMARY KEY (playlist_id, song_id),
                    FOREIGN KEY (playlist_id) REFERENCES playlists(id) ON DELETE CASCADE
                );

                CREATE TABLE IF NOT EXISTS downloads (
                    song_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    artist TEXT NOT NULL,
                    duration TEXT NOT NULL,
                    duration_seconds INTEGER NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    local_file_path TEXT NOT NULL,
                    format_label TEXT NOT NULL DEFAULT 'MP3',
                    file_size_bytes INTEGER NOT NULL DEFAULT 0,
                    channel_id TEXT NOT NULL DEFAULT '',
                    downloaded_at INTEGER NOT NULL
                );
                """
            )
            self._conn.commit()

    def close(self) -> None:
        with self._lock:
            self._conn.close()

    # --- Search History ---

    def add_search_query(self, raw_query: str) -> List[str]:
        trimmed = raw_query.strip()
        if not trimmed:
            return self.get_search_history()
        norm = trimmed.casefold()
        with self._lock:
            now_ms = self._next_timestamp()
            cur = self._conn.cursor()
            cur.execute(
                """
                INSERT INTO search_history (query_norm, query, searched_at)
                VALUES (?, ?, ?)
                ON CONFLICT(query_norm) DO UPDATE SET
                    query = excluded.query,
                    searched_at = excluded.searched_at
                """,
                (norm, trimmed, now_ms),
            )
            cur.execute(
                """
                DELETE FROM search_history
                WHERE query_norm NOT IN (
                    SELECT query_norm FROM search_history
                    ORDER BY searched_at DESC
                    LIMIT ?
                )
                """,
                (MAX_SEARCH_HISTORY_ITEMS,),
            )
            self._conn.commit()
        return self.get_search_history()

    def get_search_history(self) -> List[str]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT query FROM search_history ORDER BY searched_at DESC LIMIT ?",
                (MAX_SEARCH_HISTORY_ITEMS,),
            ).fetchall()
            return [str(r["query"]) for r in rows]

    def remove_search_query(self, query: str) -> List[str]:
        norm = query.strip().casefold()
        if norm:
            with self._lock:
                self._conn.execute("DELETE FROM search_history WHERE query_norm = ?", (norm,))
                self._conn.commit()
        return self.get_search_history()

    def clear_search_history(self) -> None:
        with self._lock:
            self._conn.execute("DELETE FROM search_history")
            self._conn.commit()

    # --- Playback History ---

    def record_playback(self, song: Song) -> None:
        with self._lock:
            now_ms = self._next_timestamp()
            self._conn.execute(
                """
                INSERT INTO playback_history (
                    song_id, title, artist, duration, duration_seconds,
                    thumbnail_url, local_file_path, is_downloaded, channel_id, played_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(song_id) DO UPDATE SET
                    title = excluded.title,
                    artist = excluded.artist,
                    duration = excluded.duration,
                    duration_seconds = excluded.duration_seconds,
                    thumbnail_url = excluded.thumbnail_url,
                    local_file_path = excluded.local_file_path,
                    is_downloaded = excluded.is_downloaded,
                    channel_id = excluded.channel_id,
                    played_at = excluded.played_at
                """,
                (
                    song.id,
                    song.title,
                    song.artist,
                    song.duration,
                    int(song.duration_seconds),
                    song.thumbnail_url,
                    song.local_file_path,
                    1 if song.is_downloaded else 0,
                    song.channel_id,
                    now_ms,
                ),
            )
            self._conn.commit()

    def get_playback_history(self, limit: int = 100) -> List[Song]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT * FROM playback_history ORDER BY played_at DESC LIMIT ?",
                (limit,),
            ).fetchall()
            return [self._row_to_song(r) for r in rows]

    def clear_playback_history(self) -> None:
        with self._lock:
            self._conn.execute("DELETE FROM playback_history")
            self._conn.commit()

    # --- Local Playlists ---

    def create_playlist(self, name: str) -> int:
        clean = name.strip() or "Playlist Baru"
        now_ms = int(time.time() * 1000)
        with self._lock:
            cur = self._conn.execute(
                "INSERT INTO playlists (name, created_at) VALUES (?, ?)",
                (clean, now_ms),
            )
            self._conn.commit()
            return int(cur.lastrowid)

    def rename_playlist(self, playlist_id: int, new_name: str) -> None:
        clean = new_name.strip()
        if not clean:
            return
        with self._lock:
            self._conn.execute(
                "UPDATE playlists SET name = ? WHERE id = ?",
                (clean, playlist_id),
            )
            self._conn.commit()

    def delete_playlist(self, playlist_id: int) -> None:
        with self._lock:
            self._conn.execute("DELETE FROM playlists WHERE id = ?", (playlist_id,))
            self._conn.commit()

    def list_playlists(self) -> List[PlaylistSummary]:
        with self._lock:
            rows = self._conn.execute(
                """
                SELECT p.id, p.name, p.created_at, COUNT(ps.song_id) AS song_count
                FROM playlists p
                LEFT JOIN playlist_songs ps ON p.id = ps.playlist_id
                GROUP BY p.id
                ORDER BY p.created_at DESC
                """
            ).fetchall()
            return [
                PlaylistSummary(
                    id=int(r["id"]),
                    name=str(r["name"]),
                    created_at=int(r["created_at"]),
                    song_count=int(r["song_count"]),
                )
                for r in rows
            ]

    def add_songs_to_playlist(self, playlist_id: int, songs: List[Song]) -> None:
        if not songs:
            return
        now_ms = int(time.time() * 1000)
        with self._lock:
            for idx, song in enumerate(songs):
                self._conn.execute(
                    """
                    INSERT OR REPLACE INTO playlist_songs (
                        playlist_id, song_id, title, artist, duration, duration_seconds,
                        thumbnail_url, local_file_path, is_downloaded, channel_id, added_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """,
                    (
                        playlist_id,
                        song.id,
                        song.title,
                        song.artist,
                        song.duration,
                        int(song.duration_seconds),
                        song.thumbnail_url,
                        song.local_file_path,
                        1 if song.is_downloaded else 0,
                        song.channel_id,
                        now_ms + idx,
                    ),
                )
            self._conn.commit()

    def remove_song_from_playlist(self, playlist_id: int, song_id: str) -> None:
        with self._lock:
            self._conn.execute(
                "DELETE FROM playlist_songs WHERE playlist_id = ? AND song_id = ?",
                (playlist_id, song_id),
            )
            self._conn.commit()

    def get_playlist_songs(self, playlist_id: int) -> List[Song]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT * FROM playlist_songs WHERE playlist_id = ? ORDER BY added_at ASC",
                (playlist_id,),
            ).fetchall()
            return [self._row_to_song(r) for r in rows]

    # --- Downloads ---

    def record_download(
        self,
        song: Song,
        local_file_path: str,
        format_label: str,
        file_size_bytes: int,
    ) -> None:
        now_ms = int(time.time() * 1000)
        with self._lock:
            self._conn.execute(
                """
                INSERT INTO downloads (
                    song_id, title, artist, duration, duration_seconds,
                    thumbnail_url, local_file_path, format_label, file_size_bytes,
                    channel_id, downloaded_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(song_id) DO UPDATE SET
                    title = excluded.title,
                    artist = excluded.artist,
                    duration = excluded.duration,
                    duration_seconds = excluded.duration_seconds,
                    thumbnail_url = excluded.thumbnail_url,
                    local_file_path = excluded.local_file_path,
                    format_label = excluded.format_label,
                    file_size_bytes = excluded.file_size_bytes,
                    channel_id = excluded.channel_id,
                    downloaded_at = excluded.downloaded_at
                """,
                (
                    song.id,
                    song.title,
                    song.artist,
                    song.duration,
                    int(song.duration_seconds),
                    song.thumbnail_url,
                    local_file_path,
                    format_label,
                    int(file_size_bytes),
                    song.channel_id,
                    now_ms,
                ),
            )
            self._conn.commit()

    def list_downloads(self) -> List[Song]:
        with self._lock:
            rows = self._conn.execute(
                "SELECT * FROM downloads ORDER BY downloaded_at DESC"
            ).fetchall()
            result: List[Song] = []
            for r in rows:
                path_str = r["local_file_path"]
                if path_str and Path(path_str).exists():
                    result.append(
                        Song(
                            id=str(r["song_id"]),
                            title=str(r["title"]),
                            artist=str(r["artist"]),
                            duration=str(r["duration"]),
                            duration_seconds=int(r["duration_seconds"]),
                            thumbnail_url=str(r["thumbnail_url"]),
                            local_file_path=path_str,
                            is_downloaded=True,
                            channel_id=str(r["channel_id"] or ""),
                        )
                    )
            return result

    def delete_download(self, song_id: str, delete_file: bool = False) -> None:
        with self._lock:
            if delete_file:
                row = self._conn.execute(
                    "SELECT local_file_path FROM downloads WHERE song_id = ?",
                    (song_id,),
                ).fetchone()
                if row and row["local_file_path"]:
                    try:
                        Path(row["local_file_path"]).unlink(missing_ok=True)
                    except OSError:
                        pass
            self._conn.execute("DELETE FROM downloads WHERE song_id = ?", (song_id,))
            self._conn.commit()

    @staticmethod
    def _row_to_song(row: sqlite3.Row) -> Song:
        return Song(
            id=str(row["song_id"]),
            title=str(row["title"]),
            artist=str(row["artist"]),
            duration=str(row["duration"]),
            duration_seconds=int(row["duration_seconds"]),
            thumbnail_url=str(row["thumbnail_url"]),
            local_file_path=row["local_file_path"],
            is_downloaded=bool(row["is_downloaded"]),
            channel_id=str(row["channel_id"] or ""),
        )
