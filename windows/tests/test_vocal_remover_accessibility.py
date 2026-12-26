from __future__ import annotations

import wx

from windows.core.config import ConfigStore
from windows.core.models import SeparationJobResult, Song, StemResult
from windows.core.speech_announce import SpeechAnnouncer
from windows.core.storage import LocalStorage
from windows.player.playback_controller import PlaybackController
from windows.services.youtube_service import YouTubeService
from windows.ui.vocal_remover_dialog import VocalRemoverDialog


class _CapturingAnnouncer(SpeechAnnouncer):
    def __init__(self) -> None:
        super().__init__(enabled=True)
        self.messages: list[str] = []

    def announce(self, text: str, interrupt: bool = True) -> None:
        self.messages.append(text)


class _DummyEngine:
    def __init__(self) -> None:
        self.is_playing = False
        self.has_media = False
        self.position_seconds = 0.0
        self.duration_seconds = 0.0
        self.played: list[str] = []

    def play_media(self, source: str, **_kwargs) -> None:
        self.played.append(source)
        self.has_media = True
        self.is_playing = True
        self.duration_seconds = 120.0

    def toggle_play_pause(self) -> bool:
        self.is_playing = not self.is_playing
        return self.is_playing

    def apply_dsp(self, **_kwargs) -> str:
        return ""

    def shutdown(self) -> None:
        pass


def test_vocal_remover_dialog_accessibility_and_navigation(tmp_path):
    app = wx.App.Get() or wx.App(False)
    announcer = _CapturingAnnouncer()
    engine = _DummyEngine()
    yt = YouTubeService(cache_dir=tmp_path / "cache")
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=yt,
        engine=engine,  # type: ignore[arg-type]
        announcer=announcer,
    )
    frame = wx.Frame(None)
    song = Song(id="vid123", title="Separuh Aku", artist="NOAH", duration="04:28", duration_seconds=268)
    dlg = VocalRemoverDialog(frame, ctrl, song)
    try:
        import ctypes

        WM_GETDLGCODE = 0x0087
        # 1. Opening announcement & readable controls (and NO Tab trap on ListBox!)
        assert any("Pemisah Vokal AI" in m for m in announcer.messages)
        assert (dlg.stems_list.GetWindowStyleFlag() & wx.WANTS_CHARS) == 0
        dlg_code = ctypes.windll.user32.SendMessageW(dlg.stems_list.GetHandle(), WM_GETDLGCODE, 0, 0)
        assert (dlg_code & 0x0002) == 0  # DLGC_WANTTAB must be False so Tab escapes cleanly
        assert dlg.model_info_txt.IsEditable() is False
        assert dlg.status_txt.IsEditable() is False
        assert dlg.stem_progress_txt.IsEditable() is False
        assert "&" in dlg.btn_start.GetLabel()
        assert "&" in dlg.btn_save_stem.GetLabel()

        # Verify Tab / Shift+Tab navigation out of empty stems_list
        dlg.Show()
        dlg.stems_list.SetFocus()
        wx.Yield()
        assert dlg.stems_list.Navigate(wx.NavigationKeyEvent.IsForward) is True
        assert dlg.FindFocus() is not dlg.stems_list
        dlg.stems_list.SetFocus()
        assert dlg.stems_list.Navigate(0) is True
        assert dlg.FindFocus() is not dlg.stems_list

        # 2. Category & model selection announces changes & updates read-only description
        announcer.messages.clear()
        dlg.choice_category.SetSelection(1)
        dlg._on_category_changed()
        assert any("Kategori" in m for m in announcer.messages)
        assert dlg.model_info_txt.GetValue().strip() != ""

        # 3. Separation progress announces milestones without flooding
        announcer.messages.clear()
        dlg._on_sep_progress("Memproses", 10)
        dlg._on_sep_progress("Memproses", 12)
        dlg._on_sep_progress("Memproses", 50)
        assert len(announcer.messages) == 2

        # 4. Success selects stem 0, focuses stems_list, enables buttons & announces
        announcer.messages.clear()
        res = SeparationJobResult(
            job_id="job1",
            title="Separuh Aku",
            model_name="BS-Roformer",
            category="Musik & Vokal",
            stems=[
                StemResult(id="1", label="Vokal Saja (Acapella)", filename="v.mp3", size_bytes=2048000, url="https://x/v.mp3"),
                StemResult(id="2", label="Musik Saja (Instrumental)", filename="i.mp3", size_bytes=2048000, url="https://x/i.mp3"),
            ],
        )
        dlg._on_sep_success(res)
        assert dlg.stems_list.GetSelection() == 0
        assert "Enter" in dlg.stems_list.GetName()
        assert dlg.btn_preview.IsEnabled()
        assert dlg.btn_pause_preview.IsEnabled()
        assert dlg.btn_save_stem.IsEnabled()
        assert any("Vokal Saja" in m for m in announcer.messages)
        assert dlg.stems_list.Navigate(wx.NavigationKeyEvent.IsForward) is True
        assert dlg.FindFocus() is not dlg.stems_list

        # 5. Preview play/pause works even when main queue is empty
        stem_file = tmp_path / "v.mp3"
        stem_file.write_bytes(b"fake-audio")
        dlg._on_stem_ready(res.stems[0], stem_file, saved=False)
        assert engine.played == [str(stem_file)]
        assert engine.is_playing is True
        ctrl.toggle_play_pause()
        assert engine.is_playing is False

        status_msg = dlg.announce_dialog_status()
        assert "Pratinjau Vokal Saja (Acapella)" in status_msg
    finally:
        dlg.Destroy()
        frame.Destroy()
        ctrl.shutdown()


def test_main_frame_lists_do_not_trap_tab_and_enter_works(tmp_path, monkeypatch):
    import ctypes
    from windows.ui.main_window import MainFrame

    monkeypatch.setattr(MainFrame, "_check_windows_update_async", lambda self, silent=True: None)
    WM_GETDLGCODE = 0x0087
    app = wx.App.Get() or wx.App(False)
    engine = _DummyEngine()
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=YouTubeService(cache_dir=tmp_path / "cache"),
        engine=engine,  # type: ignore[arg-type]
        announcer=_CapturingAnnouncer(),
    )
    mf = MainFrame(ctrl)
    try:
        mf.Show()
        assert not hasattr(mf, "search_history_list")
        assert (mf.home_list.GetWindowStyleFlag() & wx.WANTS_CHARS) == 0
        code = ctypes.windll.user32.SendMessageW(mf.home_list.GetHandle(), WM_GETDLGCODE, 0, 0)
        assert (code & 0x0002) == 0
        mf.home_list.SetFocus()
        wx.Yield()
        assert mf.home_list.Navigate(wx.NavigationKeyEvent.IsForward) is True
        assert mf.FindFocus() is not mf.home_list
    finally:
        mf.Destroy()
        ctrl.shutdown()
