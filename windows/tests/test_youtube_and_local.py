from __future__ import annotations

import json

from windows.services.local_music_scanner import scan_local_folders
from windows.services.youtube_service import (
    parse_channel_lookup_html,
    parse_channel_search_html,
    parse_youtube_search_html,
)


def test_parse_youtube_search_html_extracts_unique_videos():
    payload = {
        "contents": {
            "twoColumnSearchResultsRenderer": {
                "primaryContents": {
                    "sectionListRenderer": {
                        "contents": [
                            {
                                "itemSectionRenderer": {
                                    "contents": [
                                        {
                                            "videoRenderer": {
                                                "videoId": "vid001",
                                                "title": {"runs": [{"text": "Lagu Uji Coba"}]},
                                                "ownerText": {"runs": [{"text": "Channel Musik"}]},
                                                "lengthText": {"simpleText": "03:45"},
                                            }
                                        },
                                        {
                                            "videoRenderer": {
                                                "videoId": "vid001",
                                                "title": {"runs": [{"text": "Duplikat"}]},
                                            }
                                        },
                                    ]
                                }
                            }
                        ]
                    }
                }
            }
        }
    }
    html = f"<script>var ytInitialData = {json.dumps(payload)};</script>"
    songs = parse_youtube_search_html(html)
    assert len(songs) == 1
    assert songs[0].id == "vid001"
    assert songs[0].title == "Lagu Uji Coba"
    assert songs[0].artist == "Channel Musik"
    assert songs[0].duration_seconds == 225


def test_parse_channel_lookup_and_channel_search_html():
    lookup_payload = {
        "contents": {
            "twoColumnSearchResultsRenderer": {
                "primaryContents": {
                    "sectionListRenderer": {
                        "contents": [
                            {
                                "itemSectionRenderer": {
                                    "contents": [
                                        {
                                            "channelRenderer": {
                                                "channelId": "UCNlU3oSU8UnJ_V9uMB-cPOg",
                                                "title": {"simpleText": "Musica Studios"},
                                            }
                                        }
                                    ]
                                }
                            }
                        ]
                    }
                }
            }
        }
    }
    cid, cname = parse_channel_lookup_html(f"<script>var ytInitialData = {json.dumps(lookup_payload)};</script>")
    assert cid == "UCNlU3oSU8UnJ_V9uMB-cPOg"
    assert cname == "Musica Studios"

    ch_payload = {
        "metadata": {
            "channelMetadataRenderer": {
                "title": "Musica Studios",
                "externalId": "UCNlU3oSU8UnJ_V9uMB-cPOg",
            }
        },
        "contents": {
            "twoColumnBrowseResultsRenderer": {
                "tabs": [
                    {
                        "tabRenderer": {
                            "content": {
                                "richGridRenderer": {
                                    "contents": [
                                        {
                                            "richItemRenderer": {
                                                "content": {
                                                    "videoRenderer": {
                                                        "videoId": "vid_ch_1",
                                                        "title": {"runs": [{"text": "NOAH - Yang Terdalam"}]},
                                                        "lengthText": {"simpleText": "03:20"},
                                                    }
                                                }
                                            }
                                        }
                                    ]
                                }
                            }
                        }
                    }
                ]
            }
        },
    }
    songs = parse_channel_search_html(f"<script>var ytInitialData = {json.dumps(ch_payload)};</script>")
    assert len(songs) == 1
    assert songs[0].id == "vid_ch_1"
    assert songs[0].artist == "Musica Studios"
    assert songs[0].channel_id == "UCNlU3oSU8UnJ_V9uMB-cPOg"


def test_scan_local_folders_filters_supported_audio(tmp_path):
    music_dir = tmp_path / "Pop"
    music_dir.mkdir()
    (music_dir / "track1.mp3").write_bytes(b"fake-mp3")
    (music_dir / "track2.wav").write_bytes(b"fake-wav")
    (music_dir / "notes.txt").write_text("ignore me", encoding="utf-8")

    folders = scan_local_folders([tmp_path])
    assert len(folders) == 1
    assert folders[0].name == "Pop"
    assert [s.title for s in folders[0].songs] == ["track1", "track2"]


def test_resolve_stream_skips_403_candidate_and_caches_working_url(tmp_path, monkeypatch):
    from windows.services.youtube_service import YouTubeService

    yt = YouTubeService(cache_dir=tmp_path)
    try:
        fake_info = {
            "url": "https://cdn.example/bad_403.m4a",
            "ext": "m4a",
            "http_headers": {"User-Agent": "TestUA/1.0", "Accept-Language": "en-US"},
            "formats": [
                {
                    "url": "https://cdn.example/bad_403.m4a",
                    "ext": "m4a",
                    "acodec": "mp4a.40.2",
                    "vcodec": "none",
                    "protocol": "https",
                    "abr": 128,
                },
                {
                    "url": "https://cdn.example/good_206.webm",
                    "ext": "webm",
                    "acodec": "opus",
                    "vcodec": "none",
                    "protocol": "https",
                    "abr": 160,
                    "http_headers": {"User-Agent": "TestUA/2.0"},
                },
            ],
        }

        class FakeYDL:
            def __init__(self, opts):
                self.opts = opts

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def extract_info(self, url, download=False):
                return fake_info

        monkeypatch.setattr("windows.services.youtube_service.yt_dlp.YoutubeDL", FakeYDL)
        probed = []

        def fake_probe(url, headers):
            probed.append(url)
            return "good_206" in url

        monkeypatch.setattr(YouTubeService, "_probe_stream_url", staticmethod(fake_probe))

        stream = yt.resolve_stream("abc123", audio_only=True)
        assert stream is not None
        assert stream.url == "https://cdn.example/good_206.webm"
        assert stream.ext == "webm"
        assert stream.user_agent == "TestUA/2.0"
        assert probed == [
            "https://cdn.example/bad_403.m4a",
            "https://cdn.example/good_206.webm",
        ]
    finally:
        yt.shutdown()


def test_playback_controller_recovers_stream_error_without_false_alarm(tmp_path):
    from windows.core.config import ConfigStore
    from windows.core.models import Song
    from windows.core.speech_announce import SpeechAnnouncer
    from windows.core.storage import LocalStorage
    from windows.player.playback_controller import PlaybackController
    from windows.services.youtube_service import ResolvedAudioStream, YouTubeService

    class FakeEngine:
        def __init__(self):
            self.plays = []
            self.is_playing = True
            self.position_seconds = 12.5
            self.duration_seconds = 180.0

        def play_media(self, **kwargs):
            self.plays.append(kwargs)

        def apply_dsp(self, **kwargs):
            return ""

        def shutdown(self):
            pass

    yt = YouTubeService(cache_dir=tmp_path)
    calls = {"refresh": 0}

    def fake_resolve(video_id, audio_only=True, force_refresh=False):
        if force_refresh:
            calls["refresh"] += 1
        return ResolvedAudioStream(
            video_id=video_id,
            url="https://cdn.example/fresh.m4a",
            user_agent="UA",
            ext="m4a",
            expires_at=9999999999.0,
            http_headers={"User-Agent": "UA"},
        )

    yt.resolve_stream = fake_resolve  # type: ignore[method-assign]
    engine = FakeEngine()
    cfg = ConfigStore(config_dir=tmp_path)
    storage = LocalStorage(db_path=tmp_path / "db.db")
    ctrl = PlaybackController(
        config_store=cfg,
        storage=storage,
        youtube=yt,
        engine=engine,  # type: ignore[arg-type]
        announcer=SpeechAnnouncer(enabled=False),
    )
    errors = []
    ctrl.add_error_listener(errors.append)
    try:
        song = Song(id="vid99", title="Test Lagu", artist="Artis", duration="03:00", duration_seconds=180)
        ctrl.queue.play_song_immediately(song)
        ctrl._play_token = 1
        ctrl._fallback_cache_play_worker(song, 1)

        assert calls["refresh"] == 1
        assert len(engine.plays) == 1
        assert engine.plays[0]["source"] == "https://cdn.example/fresh.m4a"
        assert engine.plays[0]["start_seconds"] == 12.5
        assert errors == []
    finally:
        ctrl.shutdown()


def test_audio_cache_manager_chunked_range_and_lru(tmp_path):
    import threading
    from http.server import BaseHTTPRequestHandler, HTTPServer

    from windows.services.cache_manager import AudioCacheManager, parse_total_from_content_range
    from windows.services.youtube_service import ResolvedAudioStream

    assert parse_total_from_content_range("bytes 0-65535/150000") == 150000
    assert parse_total_from_content_range("bytes 0-10/*") is None

    payload = b"ABCD" * 40_000  # 160,000 bytes
    requests_seen = []

    class RangeHandler(BaseHTTPRequestHandler):
        def do_GET(self):
            rng = self.headers.get("Range", "")
            requests_seen.append(rng)
            if rng.startswith("bytes="):
                start_s, end_s = rng[6:].split("-", 1)
                start = int(start_s)
                end = min(int(end_s), len(payload) - 1)
                body = payload[start : end + 1]
                self.send_response(206)
                self.send_header("Content-Range", f"bytes {start}-{end}/{len(payload)}")
                self.send_header("Content-Length", str(len(body)))
                self.end_headers()
                self.wfile.write(body)
            else:
                self.send_response(200)
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)

        def log_message(self, format, *args):
            pass

    server = HTTPServer(("127.0.0.1", 0), RangeHandler)
    port = server.server_address[1]
    t = threading.Thread(target=server.serve_forever, daemon=True)
    t.start()

    cm = AudioCacheManager(cache_dir=tmp_path, chunk_bytes=65_536, max_cache_bytes=200_000)
    try:
        st = ResolvedAudioStream(
            video_id="range_test_1",
            url=f"http://127.0.0.1:{port}/audio.m4a",
            user_agent="TestAgent/1.0",
            ext="m4a",
            expires_at=9999999999.0,
            http_headers={"User-Agent": "TestAgent/1.0"},
        )
        out = cm.download_blocking("range_test_1", stream=st)
        assert out is not None and out.exists()
        assert out.read_bytes() == payload
        assert len(requests_seen) >= 3
        assert cm.get_cached_file("range_test_1") == out

        # Verify LRU eviction when max_cache_bytes exceeded
        older = tmp_path / "older.m4a"
        older.write_bytes(b"X" * 100_000)
        import os

        os.utime(older, (1000, 1000))
        cm.enforce_cache_limit()
        assert not older.exists()
        assert out.exists()
    finally:
        cm.shutdown()
        server.shutdown()
        server.server_close()
