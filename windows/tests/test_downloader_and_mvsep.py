from __future__ import annotations

import json

from windows.core.config import AppSettings, resolve_mvsep_token
from windows.core.models import DOWNLOAD_OPTIONS, Song
from windows.core.storage import LocalStorage
from windows.services.downloader import find_ffmpeg_executable, sanitize_filename
from windows.services.mvsep_service import (
    CAT_DRUMS,
    CAT_KEEP_BACKING,
    CAT_MUSIC_VOCALS,
    CATEGORIES,
    MODELS,
    extract_mvsep_error,
    map_clean_stem_label,
    models_for_category,
)


def test_downloads_storage_round_trip(tmp_path):
    db = LocalStorage(db_path=tmp_path / "dl.db")
    try:
        audio_file = tmp_path / "Song_A.mp3"
        audio_file.write_bytes(b"mp3-bytes")
        song = Song(id="yt_123", title="Song A", artist="Artist A", duration="03:20", duration_seconds=200)
        db.record_download(
            song=song,
            local_file_path=str(audio_file),
            format_label="Audio MP3 (192 kbps - Standar)",
            file_size_bytes=audio_file.stat().st_size,
        )

        items = db.list_downloads()
        assert len(items) == 1
        assert items[0].is_downloaded is True
        assert items[0].local_file_path == str(audio_file)

        db.delete_download("yt_123", delete_file=True)
        assert db.list_downloads() == []
        assert not audio_file.exists()
    finally:
        db.close()


def test_downloader_helpers_and_options():
    assert sanitize_filename('Lagu: Test / Rock * "Live"?') == "Lagu Test Rock Live"
    assert len(DOWNLOAD_OPTIONS) == 5
    assert any(opt.bitrate_kbps == 320 for opt in DOWNLOAD_OPTIONS)
    assert find_ffmpeg_executable() is not None


def test_mvsep_catalog_and_stem_labels():
    assert len(CATEGORIES) == 12
    assert len(MODELS) == 37
    assert len(models_for_category(CAT_MUSIC_VOCALS)) == 4

    base_model = models_for_category(CAT_MUSIC_VOCALS)[0]
    assert map_clean_stem_label("vocals", base_model) == "Vokal Saja (Acapella)"
    assert map_clean_stem_label("instrumental", base_model) == "Musik Saja (Instrumental)"

    kar_model = models_for_category(CAT_KEEP_BACKING)[0]
    assert map_clean_stem_label("other", kar_model) == "Musik + Backing Vocal"

    drum_model = models_for_category(CAT_DRUMS)[0]
    assert map_clean_stem_label("snare", drum_model) == "Snare"

    err_msg = extract_mvsep_error(json.dumps({"message": "Queue penuh"}), 400)
    assert err_msg == "Queue penuh"


def test_parse_mvsep_human_size_strings():
    from windows.services.mvsep_service import parse_size_bytes

    assert parse_size_bytes("9.84 MB") == int(9.84 * 1024 * 1024)
    assert parse_size_bytes("512 KB") == 512 * 1024
    assert parse_size_bytes("2048000") == 2048000
    assert parse_size_bytes(1024) == 1024
    assert parse_size_bytes("") == 0
    assert parse_size_bytes("invalid") == 0


def test_resolve_mvsep_token_prefers_explicit_setting():
    s = AppSettings(mvsep_api_token="explicit_test_value")
    assert resolve_mvsep_token(s) == "explicit_test_value"


def test_resolve_mvsep_token_from_pyinstaller_meipass(tmp_path, monkeypatch):
    import sys

    sec_dir = tmp_path / "windows"
    sec_dir.mkdir(parents=True)
    (sec_dir / "local_secrets.json").write_bytes(
        b"\xef\xbb\xbf" + json.dumps({"MVSEP_API_TOKEN": "bundled_meipass_token"}).encode("utf-8")
    )
    monkeypatch.delenv("MVSEP_API_TOKEN", raising=False)
    monkeypatch.setattr(sys, "_MEIPASS", str(tmp_path), raising=False)
    assert resolve_mvsep_token(AppSettings(mvsep_api_token="")) == "bundled_meipass_token"
