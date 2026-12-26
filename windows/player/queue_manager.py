from __future__ import annotations

import random
import threading
from typing import List, Optional

from windows.core.models import RepeatMode, Song


class QueueManager:
    """Thread-safe queue manager matching Android QueueManager semantics."""

    def __init__(self) -> None:
        self._lock = threading.RLock()
        self._queue: List[Song] = []
        self._current_index: int = -1
        self._is_shuffle: bool = False
        self._repeat_mode: RepeatMode = RepeatMode.OFF
        self._played_indices: set[int] = set()

    @property
    def queue(self) -> List[Song]:
        with self._lock:
            return list(self._queue)

    @property
    def current_index(self) -> int:
        with self._lock:
            return self._current_index

    @property
    def current_song(self) -> Optional[Song]:
        with self._lock:
            if 0 <= self._current_index < len(self._queue):
                return self._queue[self._current_index]
            return None

    @property
    def is_shuffle(self) -> bool:
        with self._lock:
            return self._is_shuffle

    @property
    def repeat_mode(self) -> RepeatMode:
        with self._lock:
            return self._repeat_mode

    def set_queue(self, songs: List[Song], start_index: int = 0) -> Optional[Song]:
        with self._lock:
            if not songs:
                self.clear_queue()
                return None
            self._queue = list(songs)
            valid = max(0, min(len(self._queue) - 1, int(start_index)))
            self._current_index = valid
            self._played_indices = {valid}
            return self._queue[valid]

    def play_song_immediately(self, song: Song) -> Song:
        with self._lock:
            for idx, existing in enumerate(self._queue):
                if existing.id == song.id:
                    self._current_index = idx
                    self._played_indices.add(idx)
                    return existing
            insert_idx = max(0, min(len(self._queue), self._current_index + 1))
            self._queue.insert(insert_idx, song)
            self._current_index = insert_idx
            self._played_indices.add(insert_idx)
            return song

    def add_to_next(self, song: Song) -> None:
        with self._lock:
            insert_idx = max(0, min(len(self._queue), self._current_index + 1))
            self._queue.insert(insert_idx, song)

    def add_to_queue(self, song: Song) -> None:
        with self._lock:
            if any(s.id == song.id for s in self._queue):
                return
            self._queue.append(song)

    def move_next(self, is_auto: bool = False) -> Optional[Song]:
        with self._lock:
            if not self._queue:
                return None
            if self._repeat_mode == RepeatMode.ONE and is_auto and 0 <= self._current_index < len(self._queue):
                return self._queue[self._current_index]

            if self._is_shuffle:
                unplayed = [i for i in range(len(self._queue)) if i not in self._played_indices]
                if not unplayed:
                    if self._repeat_mode == RepeatMode.ALL:
                        self._played_indices.clear()
                        unplayed = list(range(len(self._queue)))
                    else:
                        return None
                next_idx = random.choice(unplayed)
                self._current_index = next_idx
                self._played_indices.add(next_idx)
                return self._queue[next_idx]

            next_idx = self._current_index + 1
            if next_idx >= len(self._queue):
                if self._repeat_mode == RepeatMode.ALL:
                    next_idx = 0
                else:
                    return None
            self._current_index = next_idx
            self._played_indices.add(next_idx)
            return self._queue[next_idx]

    def move_previous(self) -> Optional[Song]:
        with self._lock:
            if not self._queue:
                return None
            prev_idx = self._current_index - 1
            if prev_idx < 0:
                prev_idx = len(self._queue) - 1 if self._repeat_mode == RepeatMode.ALL else 0
            self._current_index = prev_idx
            return self._queue[prev_idx]

    def toggle_shuffle(self) -> bool:
        with self._lock:
            self._is_shuffle = not self._is_shuffle
            return self._is_shuffle

    def cycle_repeat_mode(self) -> RepeatMode:
        with self._lock:
            order = [RepeatMode.OFF, RepeatMode.ALL, RepeatMode.ONE]
            next_idx = (order.index(self._repeat_mode) + 1) % len(order)
            self._repeat_mode = order[next_idx]
            return self._repeat_mode

    def clear_queue(self) -> None:
        with self._lock:
            self._queue.clear()
            self._current_index = -1
            self._played_indices.clear()

    @staticmethod
    def select_upcoming_prefetch_ids(
        queue: List[Song],
        current_index: int,
        limit: int = 2,
    ) -> List[str]:
        if not queue or limit <= 0:
            return []
        start = max(0, current_index + 1)
        if start >= len(queue):
            return []
        picked: List[str] = []
        for song in queue[start:]:
            if not song.is_downloaded and not song.id.startswith("local_") and song.id and song.id not in picked:
                picked.append(song.id)
                if len(picked) >= limit:
                    break
        return picked
