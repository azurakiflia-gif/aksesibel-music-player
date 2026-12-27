from __future__ import annotations

from windows.core.models import RepeatMode, Song
from windows.player.mpv_engine import (
    build_audio_filter_chain,
    build_eq_filter,
    build_pitch_filter,
    build_volume_filter,
)
from windows.player.queue_manager import QueueManager


def _song(sid: str, is_downloaded: bool = False) -> Song:
    return Song(id=sid, title=f"Title {sid}", artist="Artist", duration="03:00", is_downloaded=is_downloaded)


def test_queue_manager_navigation_and_prefetch_ids():
    qm = QueueManager()
    songs = [_song("y1"), _song("local_1", is_downloaded=True), _song("y2"), _song("y3")]
    assert qm.set_queue(songs, start_index=0).id == "y1"
    assert QueueManager.select_upcoming_prefetch_ids(qm.queue, qm.current_index, limit=2) == ["y2", "y3"]

    assert qm.move_next().id == "local_1"
    assert qm.move_previous().id == "y1"

    qm.cycle_repeat_mode()  # ALL
    qm.set_queue([_song("a"), _song("b")], start_index=1)
    assert qm.move_next().id == "a"

    assert qm.cycle_repeat_mode() == RepeatMode.ONE
    assert qm.move_next(is_auto=True).id == "a"


def test_dsp_filter_chain_builders():
    assert build_eq_filter([0, 0, 0, 0, 0], enabled=True) == ""
    assert build_eq_filter([6, 0, -3, 0, 4], enabled=False) == ""
    eq = build_eq_filter([6, 0, -3, 0, 4], enabled=True)
    assert "equalizer=f=60:t=q:w=1.2:g=6" in eq
    assert "equalizer=f=910:t=q:w=1.2:g=-3" in eq

    assert build_volume_filter(0) == "volume=0"
    assert build_volume_filter(100) == ""
    assert build_volume_filter(50).startswith("volume=0.")
    boost = build_volume_filter(200)
    assert "volume=" in boost and "alimiter=" in boost

    assert build_pitch_filter(0.0) == ""
    pitch = build_pitch_filter(12.0)  # clamped to +6.0 semitones
    assert pitch == "rubberband=pitch-scale=1.414214"

    chain = build_audio_filter_chain(
        eq_enabled=True,
        bands_db=[4, 0, 0, 0, 2],
        volume_percent=150,
        pitch_semitones=-2.0,
    )
    assert "rubberband=" in chain
    assert "equalizer=f=60" in chain
    assert "alimiter=" in chain


def test_mpv_engine_skips_redundant_af_updates_and_uses_gentle_cache_workers():
    from windows.player.mpv_engine import MpvPlayerEngine
    from windows.services.cache_manager import DEFAULT_PARALLEL_WORKERS

    class _FakeMpv:
        def __init__(self):
            self.af_assignments = []
            self.volume = 100
            self._af = ""

        @property
        def af(self):
            return self._af

        @af.setter
        def af(self, val):
            self._af = val
            self.af_assignments.append(val)

    eng = MpvPlayerEngine()
    fake = _FakeMpv()
    eng._mpv = fake

    eng.apply_dsp(eq_enabled=False, bands_db=[0, 0, 0, 0, 0], volume_percent=120, pitch_semitones=0.0)
    eng.apply_dsp(eq_enabled=False, bands_db=[0, 0, 0, 0, 0], volume_percent=120, pitch_semitones=0.0)
    assert len(fake.af_assignments) == 1

    eng.apply_dsp(eq_enabled=False, bands_db=[0, 0, 0, 0, 0], volume_percent=140, pitch_semitones=0.0)
    assert len(fake.af_assignments) == 2
    assert DEFAULT_PARALLEL_WORKERS <= 2
