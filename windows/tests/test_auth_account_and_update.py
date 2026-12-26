from __future__ import annotations

from windows.core.update_checker import (
    find_windows_asset,
    is_mandatory_windows_update,
    is_newer_version,
    parse_windows_changelog_bullets,
)
from windows.services.youtube_account_service import (
    extract_music_chip_token,
    parse_account_profile_json,
    parse_innertube_config,
    parse_playlist_detail_json,
    parse_playlists_json,
    parse_songs_recursively,
)
from windows.services.youtube_auth import (
    YouTubeAuthManager,
    YouTubeSession,
    build_authorization_header,
    extract_cookie_value,
    has_required_youtube_auth_cookies,
    normalize_playlist_id,
    sanitize_privacy_status,
)


def test_youtube_auth_cookie_and_sapisidhash():
    cookie = "SID=abc; SAPISID=test_sid; __Secure-3PAPISID=sec3p"
    assert extract_cookie_value(cookie, "SAPISID") == "test_sid"
    assert has_required_youtube_auth_cookies(cookie) is True
    assert has_required_youtube_auth_cookies("VISITOR=xyz") is False

    hdr1 = build_authorization_header(cookie, origin="https://www.youtube.com", timestamp_seconds=1700000000)
    hdr2 = build_authorization_header(cookie, origin="https://www.youtube.com", timestamp_seconds=1700000000)
    assert hdr1 is not None and hdr1 == hdr2
    assert hdr1.startswith("SAPISIDHASH 1700000000_")
    assert "SAPISID3PHASH 1700000000_" in hdr1
    assert sanitize_privacy_status("publik") == "PUBLIC"
    assert normalize_playlist_id("VLPL12345") == "PL12345"


def test_youtube_auth_manager_persistence(tmp_path):
    mgr = YouTubeAuthManager(data_dir=tmp_path)
    assert mgr.is_logged_in is False
    mgr.save(YouTubeSession(cookies="SAPISID=xyz; SID=123", account_name="Zulkifli"))

    reloaded = YouTubeAuthManager(data_dir=tmp_path)
    assert reloaded.is_logged_in is True
    assert reloaded.session.account_name == "Zulkifli"
    reloaded.logout()
    assert YouTubeAuthManager(data_dir=tmp_path).is_logged_in is False


def test_youtube_account_parsers():
    html = '<script>ytcfg.set({"INNERTUBE_API_KEY":"AIzaTestKey","INNERTUBE_CLIENT_VERSION":"2.2025","SESSION_INDEX":1});</script>'
    cfg = parse_innertube_config(html)
    assert cfg["api_key"] == "AIzaTestKey"
    assert cfg["auth_user"] == "1"

    profile = parse_account_profile_json(
        {
            "activeAccountHeaderRenderer": {
                "accountName": {"simpleText": "Budi Santoso"},
                "channelHandle": {"simpleText": "@budi"},
                "email": {"simpleText": "budi@example.com"},
            }
        }
    )
    assert profile == ("Budi Santoso", "@budi", "budi@example.com")

    chip = extract_music_chip_token(
        {
            "chipCloudChipRenderer": {
                "text": {"simpleText": "Musik"},
                "navigationEndpoint": {"continuationCommand": {"token": "MUSIC_TOK_1"}},
            }
        }
    )
    assert chip == "MUSIC_TOK_1"

    playlists = parse_playlists_json(
        {
            "playlistRenderer": {
                "playlistId": "VLPLabc",
                "title": {"simpleText": "Santai"},
                "videoCountText": {"simpleText": "12 video"},
            }
        }
    )
    assert len(playlists) == 1 and playlists[0].id == "PLabc" and playlists[0].title == "Santai"

    detail = parse_playlist_detail_json(
        {
            "playlistVideoRenderer": {
                "videoId": "vid999",
                "setVideoId": "set_1",
                "title": {"runs": [{"text": "Lagu Playlist"}]},
                "shortBylineText": {"runs": [{"text": "Band XYZ"}]},
                "lengthText": {"simpleText": "04:12"},
            }
        }
    )
    assert len(detail) == 1 and detail[0].song.id == "vid999" and detail[0].set_video_id == "set_1"

    feed_songs = parse_songs_recursively(
        {
            "lockupViewModel": {
                "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                "contentId": "12345678901",
                "metadata": {"lockupMetadataViewModel": {"title": {"content": "Home Song"}}},
            }
        }
    )
    assert len(feed_songs) == 1 and feed_songs[0].title == "Home Song"


def test_windows_update_checker_helpers():
    assert is_newer_version("1.0.1", "1.0.0") is True
    assert is_newer_version("win-v1.0.1", "1.0.0") is True
    assert is_newer_version("1.0.0", "1.0.0") is False

    assert is_mandatory_windows_update("- Perbaikan bug", "1.0.0", "1.0.1") is True
    assert is_mandatory_windows_update("[OPSIONAL] Tema baru", "1.0.0", "1.0.1") is False
    assert is_mandatory_windows_update("[MIN_VERSION: 1.0.1]", "1.0.0", "1.0.2") is True
    assert is_mandatory_windows_update("[MIN_VERSION: 1.0.1]", "1.0.1", "1.0.2") is False

    bullets = parse_windows_changelog_bullets("Pembaruan win-v1.0.1\n[WAJIB]\n- Dukungan Login YouTube\n- Equalizer 5-band")
    assert bullets == ["Dukungan Login YouTube", "Equalizer 5-band"]

    # Android APK only assets must NOT match Windows installer lookup
    assert find_windows_asset([{"name": "Aksesibel_Music_Player_v1.0.7.apk", "browser_download_url": "https://x/a.apk", "size": 100}]) is None
    win = find_windows_asset([{"name": "AksesibelMusicPlayer_Setup_v1.0.0.exe", "browser_download_url": "https://x/a.exe", "size": 5000}])
    assert win is not None and win[0].endswith(".exe")
