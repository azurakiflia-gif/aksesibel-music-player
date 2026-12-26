from __future__ import annotations

import threading
import time
import winreg
from pathlib import Path

import wx

from windows.core.config import ConfigStore
from windows.core.storage import LocalStorage
from windows.player.playback_controller import PlaybackController
from windows.services.file_association import (
    APP_CAPABILITIES_SUBKEY,
    APP_EXE_KEY,
    APP_NAME,
    APP_PROG_ID,
    SingleInstanceIPCServer,
    extract_media_args,
    forward_files_to_running_instance,
    register_windows_file_associations,
)
from windows.services.youtube_service import YouTubeService
from windows.tests.test_settings_and_video_mode import _CapturingAnnouncer, _DummyVideoEngine
from windows.ui.main_window import MainFrame, UserGuideDialog
from windows.ui.settings_dialog import SettingsDialog


def test_extract_media_args_filters_existing_audio_and_video(tmp_path):
    mp3 = tmp_path / "lagu.mp3"
    mp4 = tmp_path / "klip.mp4"
    txt = tmp_path / "readme.txt"
    mp3.write_bytes(b"ID3")
    mp4.write_bytes(b"ftyp")
    txt.write_text("hi", encoding="utf-8")

    found = extract_media_args(["--flag", str(txt), str(mp3), str(mp4), str(tmp_path / "missing.wav"), str(mp3)])
    assert [p.name for p in found] == ["lagu.mp3", "klip.mp4"]


def test_register_windows_file_associations_hkcu(tmp_path):
    fake_exe = tmp_path / "AksesibelMusicPlayer.exe"
    fake_exe.write_bytes(b"MZ")

    ok, cmd = register_windows_file_associations(exe_path=fake_exe, extensions=(".mp3", ".mp4"))
    assert ok is True
    assert str(fake_exe) in cmd

    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, rf"Software\Classes\.mp3\OpenWithProgids") as k:
        val, _ = winreg.QueryValueEx(k, APP_PROG_ID)
        assert val == ""
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, rf"Software\Classes\.mp4\OpenWithProgids") as k:
        val, _ = winreg.QueryValueEx(k, APP_PROG_ID)
        assert val == ""
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, rf"Software\Classes\Applications\{APP_EXE_KEY}\shell\open\command") as k:
        val, _ = winreg.QueryValueEx(k, "")
        assert str(fake_exe) in val
    with winreg.OpenKey(winreg.HKEY_CURRENT_USER, r"Software\RegisteredApplications") as k:
        cap, _ = winreg.QueryValueEx(k, APP_NAME)
        assert cap == APP_CAPABILITIES_SUBKEY

    # Re-register pointing back to the actual project command so developer registry stays clean
    register_windows_file_associations()


def test_single_instance_ipc_forwards_files(tmp_path):
    mp3 = tmp_path / "track.mp3"
    mp3.write_bytes(b"ID3")
    received = []
    done = threading.Event()

    def on_files(paths):
        received.extend(paths)
        done.set()

    srv = SingleInstanceIPCServer(on_open_files=on_files, port_file=tmp_path / "ipc.json")
    port = srv.start()
    try:
        assert port > 0
        sent = forward_files_to_running_instance([mp3], port_file=tmp_path / "ipc.json")
        assert sent is True
        assert done.wait(timeout=2.0)
        assert received == [mp3.resolve()]
    finally:
        srv.stop()


def test_main_frame_open_local_files_and_settings_assoc_buttons(tmp_path, monkeypatch):
    app = wx.App.Get() or wx.App(False)
    monkeypatch.setattr(MainFrame, "_check_windows_update_async", lambda self, silent=True: None)

    mp3 = tmp_path / "Cinta.mp3"
    mp4 = tmp_path / "Konser.mp4"
    mp3.write_bytes(b"ID3")
    mp4.write_bytes(b"ftyp")

    engine = _DummyVideoEngine()
    ctrl = PlaybackController(
        config_store=ConfigStore(config_dir=tmp_path / "cfg"),
        storage=LocalStorage(db_path=tmp_path / "db.db"),
        youtube=YouTubeService(cache_dir=tmp_path / "cache"),
        engine=engine,  # type: ignore[arg-type]
        announcer=_CapturingAnnouncer(),
    )
    mf = MainFrame(ctrl)
    try:
        assert hasattr(mf, "mi_open_local")

        # Opening audio file plays audio-only
        mf.open_local_files([mp3])
        time.sleep(0.05)
        wx.Yield()
        assert mf.home_list.GetCount() == 1
        assert engine.calls[-1]["audio_only"] is True
        assert engine.calls[-1]["source"] == str(mp3.resolve())
        assert not mf.video_container.IsShown()

        # Opening video file switches to embedded video mode automatically
        mf.open_local_files([mp4])
        time.sleep(0.05)
        wx.Yield()
        mf._refresh_transport_ui()
        assert engine.calls[-1]["audio_only"] is False
        assert engine.calls[-1]["source"] == str(mp4.resolve())
        assert mf.video_container.IsShown()

        # Settings dialog exposes Open With & Default Player buttons
        sd = SettingsDialog(mf, ctrl)
        try:
            assert hasattr(sd, "btn_register_open_with")
            assert hasattr(sd, "btn_default_apps")
        finally:
            sd.Destroy()

        # User Guide documents computer file playback & Open With
        gd = UserGuideDialog(mf, lang="id")
        try:
            txt = gd.guide_txt.GetValue()
            assert "Ctrl+B" in txt
            assert "Open with" in txt
        finally:
            gd.Destroy()
    finally:
        mf.Destroy()
        ctrl.shutdown()
