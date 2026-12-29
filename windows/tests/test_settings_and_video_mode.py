from __future__ import annotations

import wx

from windows.core.config import ConfigStore
from windows.core.models import Song
from windows.core.speech_announce import SpeechAnnouncer
from windows.core.storage import LocalStorage
from windows.player.playback_controller import PlaybackController
from windows.services.youtube_service import ResolvedAudioStream, YouTubeService
from windows.ui.main_window import MainFrame
from windows.ui.settings_dialog import SettingsDialog


class _CapturingAnnouncer(SpeechAnnouncer):
    def __init__(self) -> None:
        super().__init__(enabled=True)
        self.messages: list[str] = []

    def announce(self, text: str, interrupt: bool = True) -> None:
        self.messages.append(text)


class _DummyVideoEngine:
    def __init__(self) -> None:
        self.calls: list[dict] = []
        self.video_wid: int | None = None
        self.is_playing = False
        self.has_media = False
        self.stopped = False
        self.position_seconds = 0.0
        self.duration_seconds = 0.0

    def set_video_window_id(self, wid: int | None) -> None:
        self.video_wid = wid

    def play_media(self, **kwargs) -> None:
        self.calls.append(kwargs)
        self.has_media = True
        self.is_playing = True
        self.stopped = False

    def stop(self) -> None:
        self.is_playing = False
        self.has_media = False
        self.stopped = True

    def apply_dsp(self, **_kwargs) -> str:
        return ""

    def shutdown(self) -> None:
        pass


def test_settings_dialog_minimal_and_download_cache_only(tmp_path):
    app = wx.App.Get() or wx.App(False)
    announcer = _CapturingAnnouncer()
    cache_dir = tmp_path / "cache"
    cache_dir.mkdir()
    (cache_dir / "song1.m4a").write_bytes(b"A" * 30_000)

    yt = YouTubeService(cache_dir=cache_dir)
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=yt,
        engine=_DummyVideoEngine(),  # type: ignore[arg-type]
        announcer=announcer,
    )
    stem_cache = ctrl.mvsep.stems_cache_dir = tmp_path / "stems_cache"
    stem_cache.mkdir()
    (stem_cache / "preview_vocal.mp3").write_bytes(b"B" * 10_000)

    frame = wx.Frame(None)
    dlg = SettingsDialog(frame, ctrl)
    try:
        # Equalizer, Booster/Pitch, Login, & Check Update must NOT be in Settings
        for removed_attr in (
            "chk_eq_enabled",
            "choice_preset",
            "eq_sliders",
            "booster_slider",
            "pitch_slider",
            "btn_yt_login",
            "btn_yt_logout",
            "btn_check_update",
        ):
            assert not hasattr(dlg, removed_attr)

        # Download folder selection, download format choice & clear cache controls exist
        assert hasattr(dlg, "download_folder_txt")
        assert dlg.btn_choose_download_dir.GetLabel() == "&Pilih Jalur Unduhan"
        assert hasattr(dlg, "choice_download_format")
        assert dlg.choice_download_format.GetCount() == 5
        dlg.choice_download_format.SetSelection(2)  # mp3_320
        dlg._on_download_format_changed()
        assert ctrl.config.settings.download_format == "mp3_320"
        assert ctrl.get_preferred_download_option().code == "mp3_320"

        # Audio playback quality selector exists and updates settings + YouTubeService
        assert hasattr(dlg, "choice_audio_quality")
        assert dlg.choice_audio_quality.GetCount() == 4
        dlg.choice_audio_quality.SetSelection(3)  # low
        dlg._on_audio_quality_changed()
        assert ctrl.config.settings.audio_quality == "low"
        assert ctrl.youtube.preferred_audio_quality == "low"
        assert any("Kualitas pemutaran audio diatur ke" in m for m in announcer.messages)
        assert hasattr(dlg, "cache_status_txt")
        assert hasattr(dlg, "btn_clear_cache")
        assert "2 file" in dlg.cache_status_txt.GetValue()

        new_dl_dir = tmp_path / "CustomMusic"
        ctrl.set_download_folder(str(new_dl_dir))
        assert new_dl_dir.exists()
        assert ctrl.config.settings.download_folder == str(new_dl_dir)

        dlg._clear_cache()
        assert "0 file" in dlg.cache_status_txt.GetValue()
        assert not (cache_dir / "song1.m4a").exists()
        assert not (stem_cache / "preview_vocal.mp3").exists()
        assert any("Cache dibersihkan" in m for m in announcer.messages)
    finally:
        dlg.Destroy()
        frame.Destroy()
        ctrl.shutdown()


def test_resolve_stream_video_mode_collects_dash_video_and_audio(tmp_path, monkeypatch):
    yt = YouTubeService(cache_dir=tmp_path / "cache")
    try:
        fake_info = {
            "requested_formats": [
                {
                    "format_id": "136",
                    "url": "https://cdn.example/video720.mp4",
                    "ext": "mp4",
                    "vcodec": "avc1.4D401F",
                    "acodec": "none",
                    "http_headers": {"User-Agent": "VideoUA/1.0"},
                },
                {
                    "format_id": "140",
                    "url": "https://cdn.example/audio140.m4a",
                    "ext": "m4a",
                    "vcodec": "none",
                    "acodec": "mp4a.40.2",
                    "http_headers": {"User-Agent": "VideoUA/1.0"},
                },
            ]
        }

        class FakeYDL:
            def __init__(self, opts):
                pass

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def extract_info(self, url, download=False):
                return fake_info

        monkeypatch.setattr("windows.services.youtube_service.yt_dlp.YoutubeDL", FakeYDL)
        monkeypatch.setattr(YouTubeService, "_probe_stream_url", staticmethod(lambda url, hdrs: True))

        stream = yt.resolve_stream("vid_dash", audio_only=False)
        assert stream is not None
        assert stream.url == "https://cdn.example/video720.mp4"
        assert stream.extra_audio_url == "https://cdn.example/audio140.m4a"
    finally:
        yt.shutdown()


def test_main_frame_enter_audio_vs_alt_enter_video(tmp_path, monkeypatch):
    app = wx.App.Get() or wx.App(False)
    monkeypatch.setattr(MainFrame, "_check_windows_update_async", lambda self, silent=True: None)

    cache_dir = tmp_path / "cache"
    cache_dir.mkdir()
    # Pre-populate audio cache so Alt+Enter must bypass audio-only cache and load video
    (cache_dir / "vid1.m4a").write_bytes(b"A" * 25_000)

    yt = YouTubeService(cache_dir=cache_dir)
    resolved_modes = []

    def fake_resolve(video_id, audio_only=True, force_refresh=False):
        resolved_modes.append(audio_only)
        return ResolvedAudioStream(
            video_id=video_id,
            url="https://cdn.example/video.mp4" if not audio_only else "https://cdn.example/audio.m4a",
            user_agent="UA",
            ext="mp4" if not audio_only else "m4a",
            expires_at=9999999999.0,
            extra_audio_url="https://cdn.example/audio.m4a" if not audio_only else "",
        )

    yt.resolve_stream = fake_resolve  # type: ignore[method-assign]
    engine = _DummyVideoEngine()
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=yt,
        engine=engine,  # type: ignore[arg-type]
        announcer=_CapturingAnnouncer(),
    )
    mf = MainFrame(ctrl)
    try:
        song = Song(id="vid1", title="Separuh Aku", artist="NOAH", duration="04:28", duration_seconds=268)
        mf._search_results = [song]
        mf.home_list.Set([f"{song.title} - {song.artist} ({song.duration})"])
        mf.home_list.SetSelection(0)

        # Synchronously verify worker behavior for audio (Enter) vs video (Alt+Enter)
        ctrl._play_token += 1
        ctrl._resolve_and_play_worker(song, ctrl._play_token, audio_only=True)
        assert engine.calls[-1]["audio_only"] is True
        assert engine.calls[-1]["source"].endswith("vid1.m4a")

        ctrl._play_token += 1
        ctrl._resolve_and_play_worker(song, ctrl._play_token, audio_only=False)
        assert resolved_modes[-1] is False
        assert engine.calls[-1]["audio_only"] is False
        assert engine.calls[-1]["source"] == "https://cdn.example/video.mp4"
        assert engine.calls[-1]["extra_audio_url"] == "https://cdn.example/audio.m4a"
    finally:
        mf.Destroy()
        ctrl.shutdown()


def test_main_frame_menubar_home_dsp_embedded_video_and_fullscreen(tmp_path, monkeypatch):
    app = wx.App.Get() or wx.App(False)
    monkeypatch.setattr(MainFrame, "_check_windows_update_async", lambda self, silent=True: None)

    engine = _DummyVideoEngine()
    announcer = _CapturingAnnouncer()
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=YouTubeService(cache_dir=tmp_path / "cache"),
        engine=engine,  # type: ignore[arg-type]
        announcer=announcer,
    )
    mf = MainFrame(ctrl)
    try:
        # 1. Menu Bar items: Pengaturan, Unduh dan Vokal, Bantuan (with Petunjuk Penggunaan & Tentang; NO Akun/login, NO welcome text card)
        for attr in ("mi_settings", "mi_download", "mi_vocal", "mi_user_guide", "mi_check_update", "mi_about"):
            assert hasattr(mf, attr)
        assert not hasattr(mf, "mi_yt_login")
        assert not hasattr(mf, "mi_yt_logout")
        assert not hasattr(mf, "welcome_card")
        assert "Alt+V" in mf.mi_vocal.GetItemLabel()
        assert "Ctrl+V" not in mf.mi_vocal.GetItemLabel()
        assert "Petunjuk Penggunaan" in mf.mi_user_guide.GetItemLabelText()
        assert not hasattr(mf, "mi_search")
        assert not hasattr(mf, "mi_fullscreen")
        mb = mf.GetMenuBar()
        titles = [mb.GetMenuLabelText(i) for i in range(mb.GetMenuCount())]
        assert titles == ["Pengaturan", "Unduh dan Vokal", "Bantuan"]

        # 2. Independent app Volume (0%-200%) & Pitch controls directly on Beranda playback panel
        assert mf.volume_slider.GetValue() == 100
        ctrl.set_volume_percent(0)
        mf._refresh_dsp_ui()
        assert mf.volume_slider.GetValue() == 0
        assert mf.volume_val_lbl.GetLabel() == "0%"
        ctrl.adjust_volume(150)
        ctrl.adjust_pitch(1.5)
        mf._refresh_dsp_ui()
        assert mf.volume_slider.GetValue() == 150
        assert mf.volume_val_lbl.GetLabel() == "150%"
        assert mf.pitch_slider.GetValue() == 3
        assert mf.pitch_val_lbl.GetLabel() == "+1.5 st"

        # 3. Embedded video container wired to engine HWND & fullscreen control inside video player
        assert engine.video_wid == int(mf.video_panel.GetHandle())
        assert not mf.video_container.IsShown()
        assert hasattr(mf, "btn_video_fullscreen")

        song = Song(id="v1", title="Video Test", artist="Artis", duration="03:00", duration_seconds=180)
        ctrl.queue.play_song_immediately(song)
        ctrl._active_audio_only = False
        mf._refresh_transport_ui()
        assert mf.video_container.IsShown()
        assert mf.btn_video_fullscreen.IsShown()

        mf._toggle_video_fullscreen()
        assert mf._is_video_fullscreen is True
        assert mf.IsFullScreen() is True
        assert not mf.header_panel.IsShown()
        assert not mf.transport_panel.IsShown()
        assert mf.video_container.IsShown()

        mf._toggle_video_fullscreen()
        assert mf._is_video_fullscreen is False
        assert mf.IsFullScreen() is False
        assert mf.header_panel.IsShown()
        assert mf.transport_panel.IsShown()
        assert mf.btn_video_fullscreen.IsShown()

        # 4. Escape / Tutup Video & Berhenti closes video container & stops playback
        mf._toggle_video_fullscreen()
        assert mf._is_video_fullscreen is True
        mf._close_video_and_stop()
        assert mf._is_video_fullscreen is False
        assert mf.IsFullScreen() is False
        assert not mf.video_container.IsShown()
        assert engine.stopped is True
        assert ctrl.queue.current_song is None
        assert any("dihentikan" in m for m in announcer.messages)
    finally:
        mf.Destroy()
        ctrl.shutdown()


def _win32_msaa_name(hwnd: int) -> str:
    import ctypes

    class GUID(ctypes.Structure):
        _fields_ = [
            ("Data1", ctypes.c_uint32),
            ("Data2", ctypes.c_uint16),
            ("Data3", ctypes.c_uint16),
            ("Data4", ctypes.c_ubyte * 8),
        ]

    class VARIANT(ctypes.Structure):
        _fields_ = [
            ("vt", ctypes.c_uint16),
            ("r1", ctypes.c_uint16),
            ("r2", ctypes.c_uint16),
            ("r3", ctypes.c_uint16),
            ("val", ctypes.c_longlong),
            ("pad", ctypes.c_longlong),
        ]

    iid = GUID(0x618736E0, 0x3C3D, 0x11CF, (ctypes.c_ubyte * 8)(0x81, 0x0C, 0x00, 0xAA, 0x00, 0x38, 0x9B, 0x71))
    ptr = ctypes.c_void_p()
    ctypes.windll.oleacc.AccessibleObjectFromWindow(hwnd, 0xFFFFFFFC, ctypes.byref(iid), ctypes.byref(ptr))
    vt = ctypes.cast(ctypes.c_void_p.from_address(ptr.value), ctypes.POINTER(ctypes.c_void_p))
    proto = ctypes.WINFUNCTYPE(ctypes.c_long, ctypes.c_void_p, VARIANT, ctypes.POINTER(ctypes.c_wchar_p))
    fn = proto(vt[10])
    v = VARIANT()
    v.vt = 3
    v.val = 0
    bstr = ctypes.c_wchar_p()
    fn(ptr, v, ctypes.byref(bstr))
    return bstr.value or ""


def test_symbol_buttons_msaa_accessibility_and_language_switch(tmp_path, monkeypatch):
    app = wx.App.Get() or wx.App(False)
    monkeypatch.setattr(MainFrame, "_check_windows_update_async", lambda self, silent=True: None)

    announcer = _CapturingAnnouncer()
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=YouTubeService(cache_dir=tmp_path / "cache"),
        engine=_DummyVideoEngine(),  # type: ignore[arg-type]
        announcer=announcer,
    )
    mf = MainFrame(ctrl)
    try:
        mf.Show()
        wx.Yield()

        # 1. Top-right search button shows icon, yet Win32 MSAA reads accessible label
        assert mf.btn_toggle_search.GetLabel() == "\U0001F50D"
        assert "Telusuri" in _win32_msaa_name(mf.btn_toggle_search.GetHandle())

        # 2. Transport buttons show symbols + small sub-labels + readable MSAA names
        assert mf.btn_play_pause.GetLabel() == "\u25B6"
        assert "Putar" in _win32_msaa_name(mf.btn_play_pause.GetHandle())
        assert mf.transport_mini_labels[2].GetLabel() == "Putar"
        assert mf.transport_mini_labels[2].GetFont().GetPointSize() < mf.btn_play_pause.GetFont().GetPointSize()

        # 3. Language switching (id, en, ms) in Pengaturan menu bar updates UI & MSAA live
        assert set(mf.lang_menu_items.keys()) == {"id", "en", "ms"}

        mf._change_language("en")
        assert ctrl.config.settings.language == "en"
        assert mf.GetMenuBar().GetMenuLabelText(0) == "Settings"
        assert "Search" in _win32_msaa_name(mf.btn_toggle_search.GetHandle())
        assert "Play" in _win32_msaa_name(mf.btn_play_pause.GetHandle())
        assert mf.transport_mini_labels[2].GetLabel() == "Play"

        mf._change_language("ms")
        assert ctrl.config.settings.language == "ms"
        assert mf.GetMenuBar().GetMenuLabelText(0) == "Tetapan"
        assert "Carian" in _win32_msaa_name(mf.btn_toggle_search.GetHandle())
        assert "Main" in _win32_msaa_name(mf.btn_play_pause.GetHandle())

        mf._change_language("id")
        assert ctrl.config.settings.language == "id"
        assert mf.GetMenuBar().GetMenuLabelText(0) == "Pengaturan"

        # 4. Accessible UserGuideDialog in Bantuan / Tentang menu bar
        from windows.ui.main_window import UserGuideDialog

        guide_dlg = UserGuideDialog(mf, lang="id")
        try:
            assert guide_dlg.guide_txt.IsEditable() is False
            body = guide_dlg.guide_txt.GetValue()
            for token in ("Ctrl+F", "Alt+K", "Alt+Enter", "Alt+F", "Escape", "Ctrl+P", "Ctrl+D", "Alt+V", "Ctrl+O", "F1"):
                assert token in body
        finally:
            guide_dlg.Destroy()

        # 5. Top search bar stays anchored at the very top (above header) + search filters work
        assert not mf.search_panel.IsShown()
        mf._toggle_search_box()
        wx.Yield()
        assert mf.search_panel.IsShown()
        assert mf.search_panel.GetPosition().y < mf.header_panel.GetPosition().y
        assert mf.filter_choice.GetCount() == 4
        assert not mf.channel_panel.IsShown()
        mf.filter_choice.SetSelection(3)  # Fokus Satu Channel
        mf._on_search_filter_changed()
        assert mf.channel_panel.IsShown()
        mf._pick_channel_from_song(
            Song(id="s9", title="Separuh Aku", artist="NOAH Official", channel_id="UC_NOAH_123"),
            auto_search=False,
        )
        assert mf.channel_input.GetValue() == "NOAH Official"
        assert mf._focused_channel_id == "UC_NOAH_123"

        # 6. Slim header panel (app name only) + clear search results feature
        assert not hasattr(mf, "greeting_lbl")
        assert not hasattr(mf, "subtitle_lbl")
        assert mf.header_panel.GetSize().height <= 60
        assert not mf.btn_clear_search_results.IsEnabled()
        sample = Song(id="s10", title="Bintang di Surga", artist="NOAH", duration="04:00", duration_seconds=240)
        mf._on_search_completed("noah", [sample])
        assert mf.home_list.GetCount() == 1
        assert mf.btn_clear_search_results.IsEnabled()
        assert mf.btn_home_close_search.GetLabel() == "Kosongkan Hasil"
        assert "Alt+K" in mf.btn_clear_search_results.GetName()
        assert "Alt+K" in mf.btn_home_close_search.GetName()
        mf._close_search_results()
        assert mf.home_list.GetCount() == 0
        assert not mf.btn_clear_search_results.IsEnabled()
        assert not mf.btn_home_close_search.IsShown()

        # 7. Direct download uses saved format without confirmation, shows percentage dialog, and auto-closes on finish
        ctrl.set_download_format("mp3_320")
        started_calls = []
        monkeypatch.setattr(
            mf,
            "_start_download_worker",
            lambda song_arg, opt_arg, progress_dlg=None: started_calls.append((song_arg, opt_arg, progress_dlg)),
        )
        dl_song = Song(id="dl1", title="Mungkin Nanti", artist="NOAH", duration="04:30", duration_seconds=270)
        mf._on_search_completed("noah", [dl_song])
        mf._download_selected_home()
        assert len(started_calls) == 1
        assert started_calls[0][1].code == "mp3_320"
        prog_dlg = started_calls[0][2]
        assert prog_dlg is not None
        assert prog_dlg.IsShown() is True
        mf._on_download_progress(dl_song, 45, "Mengunduh...", prog_dlg, announce_bucket=True)
        assert prog_dlg.gauge.GetValue() == 45
        assert prog_dlg.percent_lbl.GetLabel() == "45%"
        mf._on_download_finished(dl_song, tmp_path / "Mungkin Nanti.mp3", prog_dlg)
        wx.Yield()
        assert mf._active_download_dlg is None
        assert not prog_dlg  # destroyed automatically when finished
    finally:
        mf.Destroy()
        ctrl.shutdown()


def test_audio_quality_setting_persists_and_filters_streams(tmp_path, monkeypatch):
    app = wx.App.Get() or wx.App(False)
    cfg_dir = tmp_path / "cfg"
    store = ConfigStore(config_dir=cfg_dir)
    store.settings.audio_quality = "medium"
    store.save()

    reloaded = ConfigStore(config_dir=cfg_dir)
    assert reloaded.settings.audio_quality == "medium"

    invalid_store = ConfigStore(config_dir=tmp_path / "cfg_invalid")
    invalid_store.settings.audio_quality = "nonexistent_quality"
    invalid_store.save()
    reloaded_invalid = ConfigStore(config_dir=tmp_path / "cfg_invalid")
    assert reloaded_invalid.settings.audio_quality == "auto"

    yt = YouTubeService(cache_dir=tmp_path / "cache")
    announcer = _CapturingAnnouncer()
    ctrl = PlaybackController(
        config_store=reloaded,
        storage=LocalStorage(tmp_path / "app"),
        youtube=yt,
        announcer=announcer,
    )
    try:
        # Initial preferred_audio_quality synced from ConfigStore
        assert yt.preferred_audio_quality == "medium"

        fake_info = {
            "formats": [
                {
                    "format_id": "249",
                    "url": "https://cdn.example/audio_low.webm",
                    "ext": "webm",
                    "vcodec": "none",
                    "acodec": "opus",
                    "abr": 55,
                    "http_headers": {"User-Agent": "TestUA"},
                },
                {
                    "format_id": "140",
                    "url": "https://cdn.example/audio_med.m4a",
                    "ext": "m4a",
                    "vcodec": "none",
                    "acodec": "mp4a.40.2",
                    "abr": 128,
                    "http_headers": {"User-Agent": "TestUA"},
                },
                {
                    "format_id": "251",
                    "url": "https://cdn.example/audio_high.webm",
                    "ext": "webm",
                    "vcodec": "none",
                    "acodec": "opus",
                    "abr": 256,
                    "http_headers": {"User-Agent": "TestUA"},
                },
            ]
        }

        class FakeYDL:
            def __init__(self, opts):
                pass

            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def extract_info(self, url, download=False):
                return fake_info

        monkeypatch.setattr("windows.services.youtube_service.yt_dlp.YoutubeDL", FakeYDL)
        monkeypatch.setattr(YouTubeService, "_probe_stream_url", staticmethod(lambda url, hdrs: True))

        # Medium picks ~128 kbps stream
        s_med = yt.resolve_stream("q_test", audio_only=True)
        assert s_med is not None
        assert s_med.url == "https://cdn.example/audio_med.m4a"

        # Switching quality to low clears stream cache and picks low-bitrate stream
        ctrl.set_audio_quality("low")
        assert yt.preferred_audio_quality == "low"
        s_low = yt.resolve_stream("q_test", audio_only=True)
        assert s_low is not None
        assert s_low.url == "https://cdn.example/audio_low.webm"

        # Switching quality to high picks highest-bitrate stream
        ctrl.set_audio_quality("high")
        s_high = yt.resolve_stream("q_test", audio_only=True)
        assert s_high is not None
        assert s_high.url == "https://cdn.example/audio_high.webm"
    finally:
        ctrl.shutdown()
