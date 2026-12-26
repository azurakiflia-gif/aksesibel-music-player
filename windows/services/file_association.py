from __future__ import annotations

import ctypes
import json
import logging
import os
import socket
import subprocess
import sys
import threading
from pathlib import Path
from typing import Callable, Iterable, List, Optional, Tuple

from windows.core.config import default_app_data_dir
from windows.services.local_music_scanner import SUPPORTED_MEDIA_EXTENSIONS

logger = logging.getLogger("kiffly.file_assoc")

APP_NAME = "Aksesibel Music Player"
APP_EXE_KEY = "AksesibelMusicPlayer.exe"
APP_PROG_ID = "AksesibelMusicPlayer.Media"
APP_CAPABILITIES_SUBKEY = r"Software\AksesibelMusicPlayer\Capabilities"

MEDIA_EXTENSIONS: Tuple[str, ...] = tuple(sorted(SUPPORTED_MEDIA_EXTENSIONS))


def resolve_launch_command(exe_path: Optional[Path] = None) -> Tuple[str, str]:
    """Returns `(open_command, default_icon)` suitable for Windows Registry Open With / Default Apps."""
    if exe_path is not None:
        resolved = Path(exe_path).resolve()
        return f'"{resolved}" "%1"', f'"{resolved}",0'

    if getattr(sys, "frozen", False):
        resolved = Path(sys.executable).resolve()
        return f'"{resolved}" "%1"', f'"{resolved}",0'

    repo_root = Path(__file__).resolve().parents[2]
    bundled_exe = repo_root / "windows" / "dist" / "AksesibelMusicPlayer" / "AksesibelMusicPlayer.exe"
    if bundled_exe.exists():
        resolved = bundled_exe.resolve()
        return f'"{resolved}" "%1"', f'"{resolved}",0'

    main_py = (repo_root / "windows" / "main.py").resolve()
    py_exe = Path(sys.executable).resolve()
    return f'"{py_exe}" "{main_py}" "%1"', f'"{py_exe}",0'


def extract_media_args(argv: Iterable[str]) -> List[Path]:
    """Extracts existing media file paths from CLI arguments (Open With / drag-on-exe)."""
    files: List[Path] = []
    seen: set[str] = set()
    for raw in argv:
        text = str(raw or "").strip().strip('"')
        if not text or text.startswith("-"):
            continue
        try:
            candidate = Path(text)
            if not candidate.exists() or not candidate.is_file():
                continue
            if candidate.suffix.lower() not in SUPPORTED_MEDIA_EXTENSIONS:
                continue
            resolved = str(candidate.resolve())
            norm = resolved.casefold()
            if norm in seen:
                continue
            seen.add(norm)
            files.append(candidate.resolve())
        except OSError:
            continue
    return files


def register_windows_file_associations(
    exe_path: Optional[Path] = None,
    extensions: Iterable[str] = MEDIA_EXTENSIONS,
) -> Tuple[bool, str]:
    """Registers Aksesibel Music Player in HKCU for Windows Open With & Default Apps (no admin needed)."""
    if sys.platform != "win32":
        return False, "Registrasi Open With hanya tersedia di Windows."

    try:
        import winreg
    except ImportError as exc:
        return False, str(exc)

    open_cmd, icon_path = resolve_launch_command(exe_path)
    exts = [e.lower() if e.startswith(".") else f".{e.lower()}" for e in extensions]

    try:
        root = winreg.HKEY_CURRENT_USER

        # 1. Applications\AksesibelMusicPlayer.exe (Explorer Open With + SupportedTypes)
        app_base = rf"Software\Classes\Applications\{APP_EXE_KEY}"
        with winreg.CreateKeyEx(root, app_base, 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "FriendlyAppName", 0, winreg.REG_SZ, APP_NAME)
        with winreg.CreateKeyEx(root, rf"{app_base}\DefaultIcon", 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, icon_path)
        with winreg.CreateKeyEx(root, rf"{app_base}\shell\open\command", 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, open_cmd)
        with winreg.CreateKeyEx(root, rf"{app_base}\SupportedTypes", 0, winreg.KEY_WRITE) as key:
            for ext in exts:
                winreg.SetValueEx(key, ext, 0, winreg.REG_SZ, "")

        # 2. ProgID (AksesibelMusicPlayer.Media)
        prog_base = rf"Software\Classes\{APP_PROG_ID}"
        with winreg.CreateKeyEx(root, prog_base, 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, f"{APP_NAME} Media")
            winreg.SetValueEx(key, "FriendlyTypeName", 0, winreg.REG_SZ, f"{APP_NAME} Media")
        with winreg.CreateKeyEx(root, rf"{prog_base}\DefaultIcon", 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, icon_path)
        with winreg.CreateKeyEx(root, rf"{prog_base}\shell\open\command", 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "", 0, winreg.REG_SZ, open_cmd)

        # 3. Extension OpenWithProgids + App Capabilities FileAssociations
        with winreg.CreateKeyEx(root, APP_CAPABILITIES_SUBKEY, 0, winreg.KEY_WRITE) as key:
            winreg.SetValueEx(key, "ApplicationName", 0, winreg.REG_SZ, APP_NAME)
            winreg.SetValueEx(
                key,
                "ApplicationDescription",
                0,
                winreg.REG_SZ,
                "Pemutar musik dan video aksesibel ramah pembaca layar (NVDA/JAWS).",
            )

        with winreg.CreateKeyEx(root, rf"{APP_CAPABILITIES_SUBKEY}\FileAssociations", 0, winreg.KEY_WRITE) as fa_key:
            for ext in exts:
                with winreg.CreateKeyEx(
                    root, rf"Software\Classes\{ext}\OpenWithProgids", 0, winreg.KEY_WRITE
                ) as ow_key:
                    winreg.SetValueEx(ow_key, APP_PROG_ID, 0, winreg.REG_SZ, "")
                winreg.SetValueEx(fa_key, ext, 0, winreg.REG_SZ, APP_PROG_ID)

        # 4. RegisteredApplications (appears in Windows Settings -> Default Apps)
        with winreg.CreateKeyEx(root, r"Software\RegisteredApplications", 0, winreg.KEY_WRITE) as reg_key:
            winreg.SetValueEx(reg_key, APP_NAME, 0, winreg.REG_SZ, APP_CAPABILITIES_SUBKEY)

        try:
            ctypes.windll.shell32.SHChangeNotify(0x08000000, 0x0000, None, None)
        except Exception:
            pass

        return True, open_cmd
    except Exception as exc:
        logger.warning("Failed to register Windows file associations: %s", exc)
        return False, str(exc)


def open_windows_default_apps_settings() -> bool:
    """Opens Windows Default Apps Settings so user can set Aksesibel Music Player as default."""
    if sys.platform != "win32":
        return False
    try:
        os.startfile("ms-settings:defaultapps")
        return True
    except Exception:
        try:
            subprocess.Popen(["cmd", "/c", "start", "", "ms-settings:defaultapps"])
            return True
        except Exception as exc:
            logger.warning("Could not open ms-settings:defaultapps: %s", exc)
            return False


def _default_ipc_port_file() -> Path:
    d = default_app_data_dir()
    d.mkdir(parents=True, exist_ok=True)
    return d / "ipc_port.json"


class SingleInstanceIPCServer:
    """Loopback TCP server allowing a second Explorer 'Open With' invocation to hand off files cleanly."""

    def __init__(
        self,
        on_open_files: Callable[[List[Path]], None],
        on_focus: Optional[Callable[[], None]] = None,
        port_file: Optional[Path] = None,
    ) -> None:
        self._on_open_files = on_open_files
        self._on_focus = on_focus
        self._port_file = port_file or _default_ipc_port_file()
        self._sock: Optional[socket.socket] = None
        self._running = False
        self._thread: Optional[threading.Thread] = None
        self.port: int = 0

    def start(self) -> int:
        if self._running:
            return self.port
        srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        srv.bind(("127.0.0.1", 0))
        srv.listen(4)
        srv.settimeout(0.5)
        self.port = int(srv.getsockname()[1])
        self._sock = srv
        self._running = True
        self._port_file.parent.mkdir(parents=True, exist_ok=True)
        self._port_file.write_text(json.dumps({"port": self.port}), encoding="utf-8")
        self._thread = threading.Thread(target=self._accept_loop, daemon=True)
        self._thread.start()
        return self.port

    def _accept_loop(self) -> None:
        while self._running and self._sock is not None:
            try:
                conn, _addr = self._sock.accept()
            except socket.timeout:
                continue
            except OSError:
                break
            try:
                with conn:
                    conn.settimeout(2.0)
                    chunks: List[bytes] = []
                    while True:
                        buf = conn.recv(4096)
                        if not buf:
                            break
                        chunks.append(buf)
                    payload = json.loads(b"".join(chunks).decode("utf-8"))
                    raw_files = payload.get("files") or []
                    paths = extract_media_args(raw_files)
                    if paths:
                        self._on_open_files(paths)
                    elif payload.get("focus") and self._on_focus is not None:
                        self._on_focus()
            except Exception:
                continue

    def stop(self) -> None:
        self._running = False
        if self._sock is not None:
            try:
                self._sock.close()
            except OSError:
                pass
            self._sock = None
        try:
            if self._port_file.exists():
                data = json.loads(self._port_file.read_text(encoding="utf-8"))
                if int(data.get("port", 0)) == self.port:
                    self._port_file.unlink(missing_ok=True)
        except Exception:
            pass


def forward_files_to_running_instance(
    files: List[Path],
    port_file: Optional[Path] = None,
    timeout: float = 1.5,
) -> bool:
    """Sends file paths (or focus request) to an already-running MainFrame IPC server."""
    pf = port_file or _default_ipc_port_file()
    if not pf.exists():
        return False
    try:
        data = json.loads(pf.read_text(encoding="utf-8"))
        port = int(data.get("port", 0))
        if port <= 0:
            return False
        payload = json.dumps({"files": [str(p) for p in files], "focus": True}).encode("utf-8")
        with socket.create_connection(("127.0.0.1", port), timeout=timeout) as sock:
            sock.sendall(payload)
        return True
    except Exception:
        return False
