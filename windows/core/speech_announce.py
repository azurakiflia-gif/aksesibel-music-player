from __future__ import annotations

import logging
import threading

logger = logging.getLogger("kiffly.speech")


class SpeechAnnouncer:
    """Delivers spoken announcements to NVDA / JAWS / Windows screen readers when active."""

    def __init__(self, enabled: bool = True) -> None:
        self.enabled = enabled
        self._lock = threading.Lock()
        self._output = None
        self._init_attempted = False

    def _ensure_output(self) -> None:
        if self._init_attempted:
            return
        self._init_attempted = True
        try:
            from accessible_output2.outputs import auto

            self._output = auto.Auto()
        except Exception as exc:
            logger.debug("accessible_output2 unavailable: %s", exc)
            self._output = None

    def announce(self, text: str, interrupt: bool = True) -> bool:
        if not self.enabled:
            return False
        message = text.strip()
        if not message:
            return False
        with self._lock:
            self._ensure_output()
            if self._output is None:
                return False
            try:
                self._output.output(message, interrupt=interrupt)
                return True
            except Exception as exc:
                logger.debug("Speech output failed: %s", exc)
                return False
