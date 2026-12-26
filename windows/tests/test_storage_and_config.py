from __future__ import annotations

from windows.core.config import AppSettings, ConfigStore
from windows.core.models import Song
from windows.core.storage import LocalStorage


def test_config_store_clamps_and_persists(tmp_path):
    store = ConfigStore(config_dir=tmp_path)
    assert store.settings.volume_percent == 100
    store.save(
        AppSettings(
            eq_enabled=True,
            eq_preset="Bass Boost",
            eq_bands=[99, -99, 3, 0, -2],
            volume_percent=250,
            pitch_semitones=-8.3,
        )
    )
    reloaded = ConfigStore(config_dir=tmp_path).settings
    assert reloaded.eq_enabled is True
    assert reloaded.eq_bands == [12, -12, 3, 0, -2]
    assert reloaded.volume_percent == 200
    assert reloaded.pitch_semitones == -6.0


def test_search_history_deduplicates_caps_and_clears(tmp_path):
    db = LocalStorage(db_path=tmp_path / "test.db")
    try:
        for i in range(1, 20):
            db.add_search_query(f"Lagu {i}")
        db.add_search_query("  lagu 5 ")
        hist = db.get_search_history()
        assert len(hist) == 15
        assert hist[0] == "lagu 5"

        hist = db.remove_search_query("Lagu 19")
        assert "Lagu 19" not in hist

        db.clear_search_history()
        assert db.get_search_history() == []
    finally:
        db.close()


def test_playlists_and_playback_history(tmp_path):
    db = LocalStorage(db_path=tmp_path / "test.db")
    try:
        s1 = Song(id="abc", title="Lagu A", artist="Artis A", duration="03:10", duration_seconds=190)
        s2 = Song(id="def", title="Lagu B", artist="Artis B", duration="04:00", duration_seconds=240)
        db.record_playback(s1)
        db.record_playback(s2)
        assert [s.id for s in db.get_playback_history()] == ["def", "abc"]

        pid = db.create_playlist("Favorit")
        db.add_songs_to_playlist(pid, [s1, s2])
        pls = db.list_playlists()
        assert len(pls) == 1 and pls[0].song_count == 2
        assert [s.id for s in db.get_playlist_songs(pid)] == ["abc", "def"]

        db.remove_song_from_playlist(pid, "abc")
        assert [s.id for s in db.get_playlist_songs(pid)] == ["def"]
        db.delete_playlist(pid)
        assert db.list_playlists() == []
    finally:
        db.close()
