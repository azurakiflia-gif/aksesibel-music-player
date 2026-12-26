from __future__ import annotations

import logging
import sys
from pathlib import Path

# Allow running `python windows/main.py` from repo root or inside `windows/`
REPO_ROOT = Path(__file__).resolve().parents[1]
if str(REPO_ROOT) not in sys.path:
    sys.path.insert(0, str(REPO_ROOT))

import wx

from windows.player.playback_controller import PlaybackController
from windows.services.file_association import (
    SingleInstanceIPCServer,
    extract_media_args,
    forward_files_to_running_instance,
    register_windows_file_associations,
)
from windows.ui.main_window import MainFrame


def main() -> int:
    if "--login-webview" in sys.argv:
        from windows.services.youtube_auth import run_webview_login_dialog

        return run_webview_login_dialog()

    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s [%(levelname)s] %(name)s: %(message)s",
    )

    media_files = extract_media_args(sys.argv[1:])

    if getattr(sys, "frozen", False):
        register_windows_file_associations()

    app = wx.App(False)
    checker = wx.SingleInstanceChecker("AksesibelMusicPlayerWindows")
    if checker.IsAnotherRunning():
        if forward_files_to_running_instance(media_files):
            return 0
        wx.MessageBox(
            "Aksesibel Music Player sudah berjalan.",
            "Aksesibel Music Player",
            wx.OK | wx.ICON_INFORMATION,
        )
        return 0

    controller = PlaybackController()
    frame = MainFrame(controller)
    ipc = SingleInstanceIPCServer(
        on_open_files=lambda paths: wx.CallAfter(frame.open_local_files, paths),
        on_focus=lambda: wx.CallAfter(frame._focus_window),
    )
    try:
        ipc.start()
    except Exception:
        pass

    frame.Show()
    if media_files:
        wx.CallAfter(frame.open_local_files, media_files)

    try:
        app.MainLoop()
    finally:
        ipc.stop()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
