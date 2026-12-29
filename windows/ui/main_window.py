from __future__ import annotations

import os
import subprocess
import threading
from pathlib import Path
from typing import List, Optional

import wx

from windows.core.i18n import LANGUAGE_LABELS, SUPPORTED_LANGUAGES, tr
from windows.core.models import RepeatMode, Song, format_duration
from windows.core.update_checker import (
    APP_VERSION_WINDOWS,
    WindowsUpdateInfo,
    check_latest_windows_release,
    download_windows_installer,
)
from windows.player.playback_controller import PlaybackController
from windows.services.youtube_service import (
    SEARCH_FILTER_CHANNEL,
    SEARCH_FILTER_NEWEST,
    SEARCH_FILTER_RELEVANCE,
    SEARCH_FILTER_VIEWS,
)
from windows.ui.accessibility import bind_accessible_label
from windows.ui.settings_dialog import SettingsDialog
from windows.ui.theme import (
    CARD_ALT_BG,
    CARD_BG,
    CYAN_ACCENT,
    DARK_BG,
    ELEVATED_BG,
    HairlineDivider,
    PRIMARY_PURPLE,
    PRIMARY_PURPLE_HOVER,
    RoundedCardPanel,
    TEXT_MUTED,
    TEXT_PRIMARY,
    TEXT_SECONDARY,
    make_font,
    style_modern_button,
)
from windows.ui.vocal_remover_dialog import VocalRemoverDialog

SURFACE_BG = CARD_BG


class UserGuideDialog(wx.Dialog):
    """Accessible dark-studio User Guide & Keyboard Shortcuts dialog."""

    def __init__(self, parent: wx.Window, lang: str = "id") -> None:
        super().__init__(
            parent,
            title=tr(lang, "guide_title"),
            size=(660, 520),
            style=wx.DEFAULT_DIALOG_STYLE | wx.RESIZE_BORDER,
        )
        self.SetBackgroundColour(DARK_BG)
        self.SetMinSize((540, 420))

        panel = wx.Panel(self, style=wx.TAB_TRAVERSAL)
        panel.SetBackgroundColour(DARK_BG)
        panel.SetFont(make_font(panel, 0))
        root = wx.BoxSizer(wx.VERTICAL)

        card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12, accent_top=True)
        card_box = wx.BoxSizer(wx.VERTICAL)

        intro_lbl = wx.StaticText(card, label=tr(lang, "guide_intro"))
        intro_lbl.SetForegroundColour(CYAN_ACCENT)
        intro_lbl.SetFont(make_font(intro_lbl, 0, bold=True))
        card_box.Add(intro_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)

        guide_wrap = RoundedCardPanel(card, bg_colour=CARD_ALT_BG, radius=8)
        gw_box = wx.BoxSizer(wx.VERTICAL)
        self.guide_txt = wx.TextCtrl(
            guide_wrap,
            value=tr(lang, "guide_body"),
            style=wx.TE_MULTILINE | wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.guide_txt.SetName(tr(lang, "guide_title"))
        self.guide_txt.SetBackgroundColour(CARD_ALT_BG)
        self.guide_txt.SetForegroundColour(TEXT_PRIMARY)
        self.guide_txt.SetFont(make_font(self.guide_txt, 0))
        gw_box.Add(self.guide_txt, 1, wx.EXPAND | wx.ALL, 10)
        guide_wrap.SetSizer(gw_box)
        card_box.Add(guide_wrap, 1, wx.EXPAND | wx.ALL, 14)

        btn_row = wx.BoxSizer(wx.HORIZONTAL)
        btn_close = wx.Button(card, id=wx.ID_CLOSE, label=tr(lang, "btn_close"), size=(110, 34), style=wx.BORDER_NONE)
        style_modern_button(btn_close, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
        btn_close.SetFont(make_font(btn_close, 0, bold=True))
        btn_close.Bind(wx.EVT_BUTTON, lambda _e: self.Close())
        btn_row.AddStretchSpacer(1)
        btn_row.Add(btn_close, 0)
        card_box.Add(btn_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 14)

        card.SetSizer(card_box)
        root.Add(card, 1, wx.EXPAND | wx.ALL, 14)
        panel.SetSizer(root)

        outer = wx.BoxSizer(wx.VERTICAL)
        outer.Add(panel, 1, wx.EXPAND)
        self.SetSizer(outer)
        self.Bind(wx.EVT_CHAR_HOOK, self._on_char_hook)
        self.CentreOnParent()
        self.guide_txt.SetFocus()

    def _on_char_hook(self, event: wx.KeyEvent) -> None:
        if event.GetKeyCode() == wx.WXK_ESCAPE:
            self.Close()
        else:
            event.Skip()


class DownloadProgressDialog(wx.Dialog):
    """Accessible live download percentage window that auto-closes when download finishes."""

    def __init__(self, parent: wx.Window, song: Song, option_label: str, lang: str = "id") -> None:
        super().__init__(
            parent,
            title=tr(lang, "dl_prog_title"),
            size=(480, 210),
            style=wx.DEFAULT_DIALOG_STYLE,
        )
        self.SetBackgroundColour(DARK_BG)
        self.SetMinSize((420, 190))

        panel = wx.Panel(self, style=wx.TAB_TRAVERSAL)
        panel.SetBackgroundColour(DARK_BG)
        panel.SetFont(make_font(panel, 0))
        root = wx.BoxSizer(wx.VERTICAL)

        card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12, accent_top=True)
        c_box = wx.BoxSizer(wx.VERTICAL)

        self.song_lbl = wx.StaticText(card, label=f"{song.title} - {song.artist}")
        self.song_lbl.SetForegroundColour(TEXT_PRIMARY)
        self.song_lbl.SetFont(make_font(self.song_lbl, 1, bold=True))

        self.format_lbl = wx.StaticText(card, label=option_label)
        self.format_lbl.SetForegroundColour(CYAN_ACCENT)
        self.format_lbl.SetFont(make_font(self.format_lbl, -1, bold=True))

        prog_row = wx.BoxSizer(wx.HORIZONTAL)
        status_wrap = RoundedCardPanel(card, bg_colour=CARD_ALT_BG, radius=8)
        sw_box = wx.BoxSizer(wx.VERTICAL)
        self.status_txt = wx.TextCtrl(
            status_wrap,
            value=tr(lang, "dl_prog_preparing"),
            style=wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.status_txt.SetName("Status progres unduhan")
        self.status_txt.SetBackgroundColour(CARD_ALT_BG)
        self.status_txt.SetForegroundColour(TEXT_PRIMARY)
        sw_box.Add(self.status_txt, 1, wx.EXPAND | wx.ALL, 6)
        status_wrap.SetSizer(sw_box)

        self.percent_lbl = wx.StaticText(card, label="0%", size=(48, -1), style=wx.ALIGN_RIGHT)
        self.percent_lbl.SetForegroundColour(CYAN_ACCENT)
        self.percent_lbl.SetFont(make_font(self.percent_lbl, 1, bold=True))

        prog_row.Add(status_wrap, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        prog_row.Add(self.percent_lbl, 0, wx.ALIGN_CENTER_VERTICAL)

        self.gauge = wx.Gauge(card, range=100, size=(-1, 14))
        self.gauge.SetName("Persentase progres unduhan")

        c_box.Add(self.song_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)
        c_box.Add(self.format_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 4)
        c_box.Add(prog_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)
        c_box.Add(self.gauge, 0, wx.EXPAND | wx.ALL, 14)
        card.SetSizer(c_box)

        root.Add(card, 1, wx.EXPAND | wx.ALL, 12)
        panel.SetSizer(root)
        outer = wx.BoxSizer(wx.VERTICAL)
        outer.Add(panel, 1, wx.EXPAND)
        self.SetSizer(outer)
        self.CentreOnParent()

    def update_progress(self, pct: int, msg: str) -> None:
        clamped = max(0, min(100, int(pct)))
        self.gauge.SetValue(clamped)
        self.percent_lbl.SetLabel(f"{clamped}%")
        self.status_txt.SetValue(f"{clamped}% - {msg}")

    def close_safely(self) -> None:
        if self:
            if self.IsShown():
                self.Hide()
            self.Destroy()


class _MediaFileDropTarget(wx.FileDropTarget):
    """Allows dropping audio/video files from Windows Explorer directly onto the window."""

    def __init__(self, on_files_cb) -> None:
        super().__init__()
        self._on_files_cb = on_files_cb

    def OnDropFiles(self, x: int, y: int, filenames: List[str]) -> bool:
        from windows.services.file_association import extract_media_args

        valid = extract_media_args(filenames)
        if valid:
            wx.CallAfter(self._on_files_cb, valid)
            return True
        return False


class MainFrame(wx.Frame):
    """Main accessible wxPython frame: clean search-only Home + Menu Bar / Ctrl+O Settings."""

    def __init__(self, controller: PlaybackController) -> None:
        super().__init__(
            None,
            title="Aksesibel Music Player (Windows)",
            size=(980, 720),
            style=wx.DEFAULT_FRAME_STYLE,
        )
        self.controller = controller
        self.SetMinSize((780, 560))
        self.SetBackgroundColour(DARK_BG)

        self._search_results: List[Song] = []
        self._search_filter_keys = (
            SEARCH_FILTER_RELEVANCE,
            SEARCH_FILTER_NEWEST,
            SEARCH_FILTER_VIEWS,
            SEARCH_FILTER_CHANNEL,
        )
        self._focused_channel_id = ""
        self._focused_channel_label = ""
        self._is_seeking = False
        self._settings_dialog: Optional[SettingsDialog] = None
        self._active_download_dlg: Optional[DownloadProgressDialog] = None
        self._active_vocal_dlg: Optional[VocalRemoverDialog] = None
        self._dsp_slider_timer: Optional[wx.CallLater] = None
        self._is_video_fullscreen = False
        self._search_was_shown = False

        self._build_menu_bar()
        self._build_ui()
        self._bind_shortcuts()
        self.Bind(wx.EVT_CHAR_HOOK, self._on_char_hook)

        self.controller.add_state_listener(lambda: wx.CallAfter(self._refresh_transport_ui))
        self.controller.add_position_listener(
            lambda pos, dur: wx.CallAfter(self._refresh_position_ui, pos, dur)
        )
        self.controller.add_error_listener(
            lambda msg: wx.CallAfter(self._show_status_message, msg)
        )
        self.Bind(wx.EVT_CLOSE, self._on_close)

        self._refresh_dsp_ui()
        self._apply_language()
        self._check_windows_update_async(silent=True)
        self.Centre()

    def _lang(self) -> str:
        return self.controller.config.settings.language

    def _t(self, key: str, **kwargs) -> str:
        return tr(self._lang(), key, **kwargs)

    def _style_control(self, ctrl: wx.Window, fg=TEXT_PRIMARY, bg=ELEVATED_BG, hover_bg=None) -> None:
        if isinstance(ctrl, wx.Button):
            style_modern_button(ctrl, fg=fg, bg=bg, hover_bg=hover_bg)
        else:
            ctrl.SetForegroundColour(fg)
            ctrl.SetBackgroundColour(bg)

    def _build_menu_bar(self) -> None:
        menubar = wx.MenuBar()
        lang = self._lang()

        menu_settings = wx.Menu()
        self.mi_settings = menu_settings.Append(
            wx.ID_PREFERENCES,
            tr(lang, "mi_settings"),
            tr(lang, "mi_settings_help"),
        )
        menu_lang = wx.Menu()
        self.lang_menu_items: dict[str, wx.MenuItem] = {}
        for code in SUPPORTED_LANGUAGES:
            item = menu_lang.AppendRadioItem(wx.NewIdRef(), LANGUAGE_LABELS[code])
            self.lang_menu_items[code] = item
            self.Bind(wx.EVT_MENU, lambda _e, c=code: self._change_language(c), item)
        if lang in self.lang_menu_items:
            self.lang_menu_items[lang].Check(True)
        self.mi_language_sub = menu_settings.AppendSubMenu(menu_lang, tr(lang, "mi_language"))
        menu_settings.AppendSeparator()
        self.mi_exit = menu_settings.Append(wx.ID_EXIT, tr(lang, "mi_exit"), tr(lang, "mi_exit"))
        self.Bind(wx.EVT_MENU, lambda _e: self._open_settings_dialog(), self.mi_settings)
        self.Bind(wx.EVT_MENU, lambda _e: self.Close(True), self.mi_exit)

        menu_tools = wx.Menu()
        self.mi_open_local = menu_tools.Append(
            wx.NewIdRef(),
            tr(lang, "mi_open_local"),
            "Putar file musik atau video yang ada di komputer",
        )
        menu_tools.AppendSeparator()
        self.mi_download = menu_tools.Append(
            wx.NewIdRef(),
            tr(lang, "mi_download"),
            "Unduh lagu terpilih (MP3 / M4A / MP4)",
        )
        self.mi_vocal = menu_tools.Append(
            wx.NewIdRef(),
            tr(lang, "mi_vocal"),
            "Buka Pemisah Vokal AI MVSEP",
        )
        self.Bind(wx.EVT_MENU, lambda _e: self._open_local_file_dialog(), self.mi_open_local)
        self.Bind(wx.EVT_MENU, lambda _e: self._download_selected_home(), self.mi_download)
        self.Bind(
            wx.EVT_MENU,
            lambda _e: self._open_vocal_remover(self._selected_home_or_current()),
            self.mi_vocal,
        )

        menu_help = wx.Menu()
        self.mi_user_guide = menu_help.Append(
            wx.ID_HELP,
            tr(lang, "mi_user_guide"),
            tr(lang, "mi_user_guide_help"),
        )
        self.mi_check_update = menu_help.Append(
            wx.NewIdRef(),
            tr(lang, "mi_check_update"),
            "Periksa rilis terbaru versi Windows di GitHub",
        )
        self.mi_about = menu_help.Append(
            wx.ID_ABOUT,
            tr(lang, "mi_about"),
            "Informasi versi aplikasi dan pintasan keyboard",
        )
        self.Bind(wx.EVT_MENU, lambda _e: self._show_user_guide_dialog(), self.mi_user_guide)
        self.Bind(wx.EVT_MENU, lambda _e: self._check_windows_update_async(silent=False), self.mi_check_update)
        self.Bind(wx.EVT_MENU, lambda _e: self._show_about_dialog(), self.mi_about)

        menubar.Append(menu_settings, tr(lang, "menu_settings"))
        menubar.Append(menu_tools, tr(lang, "menu_tools"))
        menubar.Append(menu_help, tr(lang, "menu_help"))
        self._menu_bar = menubar
        self.SetMenuBar(menubar)

    def _build_ui(self) -> None:
        root = wx.Panel(self)
        root.SetBackgroundColour(DARK_BG)
        root.SetFont(make_font(root, 0))
        main_sizer = wx.BoxSizer(wx.VERTICAL)

        # --- Expandable Top Search & Filter Bar (anchored at the very top, hidden initially) ---
        self.search_panel = RoundedCardPanel(root, bg_colour=CARD_BG, radius=12, accent_top=True)
        search_sizer = wx.BoxSizer(wx.VERTICAL)

        search_row = wx.BoxSizer(wx.HORIZONTAL)
        search_wrap = RoundedCardPanel(self.search_panel, bg_colour=CARD_ALT_BG, radius=8)
        sw_box = wx.BoxSizer(wx.VERTICAL)
        self.search_input = wx.TextCtrl(
            search_wrap,
            style=wx.TE_PROCESS_ENTER | wx.BORDER_NONE,
        )
        self.search_input.SetName("Cari lagu atau artis")
        self.search_input.SetHint(self._t("search_hint"))
        self._style_control(self.search_input, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.search_input.Bind(wx.EVT_TEXT_ENTER, lambda _e: self._confirm_search())
        sw_box.Add(self.search_input, 1, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP | wx.BOTTOM, 6)
        search_wrap.SetSizer(sw_box)

        self.filter_choice = wx.Choice(
            self.search_panel,
            choices=[
                self._t("filter_relevance"),
                self._t("filter_newest"),
                self._t("filter_views"),
                self._t("filter_channel"),
            ],
        )
        self.filter_choice.SetName(self._t("filter_acc"))
        self.filter_choice.SetSelection(0)
        self.filter_choice.Bind(wx.EVT_CHOICE, lambda _e: self._on_search_filter_changed())

        self.btn_confirm_search = wx.Button(self.search_panel, label="Cari", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_confirm_search.SetName("Konfirmasi penelusuran")
        self._style_control(self.btn_confirm_search, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
        self.btn_confirm_search.SetFont(make_font(self.btn_confirm_search, 0, bold=True))
        self.btn_confirm_search.Bind(wx.EVT_BUTTON, lambda _e: self._confirm_search())

        self.btn_voice_search = wx.Button(self.search_panel, label="Suara", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_voice_search.SetName("Penelusuran suara")
        self._style_control(self.btn_voice_search, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_voice_search.Bind(wx.EVT_BUTTON, lambda _e: self._start_voice_search())

        self.btn_clear_input = wx.Button(self.search_panel, label="Hapus Teks", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_clear_input.SetName("Hapus teks pencarian")
        self._style_control(self.btn_clear_input, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        self.btn_clear_input.Bind(wx.EVT_BUTTON, lambda _e: self._clear_search_input())

        self.btn_clear_search_results = wx.Button(
            self.search_panel,
            label=self._t("btn_close_search"),
            size=(-1, 30),
            style=wx.BORDER_NONE,
        )
        self.btn_clear_search_results.SetName("Kosongkan hasil pencarian (Alt+K)")
        self._style_control(self.btn_clear_search_results, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        self.btn_clear_search_results.Disable()
        self.btn_clear_search_results.Bind(wx.EVT_BUTTON, lambda _e: self._close_search_results())

        search_row.Add(search_wrap, 1, wx.RIGHT | wx.ALIGN_CENTER_VERTICAL, 8)
        search_row.Add(self.filter_choice, 0, wx.RIGHT | wx.ALIGN_CENTER_VERTICAL, 8)
        search_row.Add(self.btn_confirm_search, 0, wx.RIGHT | wx.ALIGN_CENTER_VERTICAL, 6)
        search_row.Add(self.btn_voice_search, 0, wx.RIGHT | wx.ALIGN_CENTER_VERTICAL, 6)
        search_row.Add(self.btn_clear_input, 0, wx.RIGHT | wx.ALIGN_CENTER_VERTICAL, 6)
        search_row.Add(self.btn_clear_search_results, 0, wx.ALIGN_CENTER_VERTICAL)
        search_sizer.Add(search_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)

        # Single-channel focus row (visible only when Filter: Fokus Satu Channel is selected)
        self.channel_panel = wx.Panel(self.search_panel)
        self.channel_panel.SetBackgroundColour(CARD_BG)
        ch_row = wx.BoxSizer(wx.HORIZONTAL)
        self.channel_lbl = wx.StaticText(self.channel_panel, label=self._t("channel_lbl"))
        self.channel_lbl.SetForegroundColour(CYAN_ACCENT)
        self.channel_lbl.SetFont(make_font(self.channel_lbl, 0, bold=True))

        ch_wrap = RoundedCardPanel(self.channel_panel, bg_colour=CARD_ALT_BG, radius=8)
        cw_box = wx.BoxSizer(wx.VERTICAL)
        self.channel_input = wx.TextCtrl(
            ch_wrap,
            style=wx.TE_PROCESS_ENTER | wx.BORDER_NONE,
        )
        self.channel_input.SetName(self._t("channel_hint"))
        self.channel_input.SetHint(self._t("channel_hint"))
        self._style_control(self.channel_input, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.channel_input.Bind(wx.EVT_TEXT_ENTER, lambda _e: self._confirm_search())
        self.channel_input.Bind(wx.EVT_TEXT, lambda _e: self._on_channel_text_edited())
        cw_box.Add(self.channel_input, 1, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP | wx.BOTTOM, 5)
        ch_wrap.SetSizer(cw_box)

        self.btn_pick_channel = wx.Button(
            self.channel_panel,
            label=self._t("btn_pick_channel"),
            size=(-1, 28),
            style=wx.BORDER_NONE,
        )
        self.btn_pick_channel.SetName("Ambil nama channel dari lagu yang sedang dipilih atau diputar")
        self._style_control(self.btn_pick_channel, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_pick_channel.Bind(
            wx.EVT_BUTTON,
            lambda _e: self._pick_channel_from_song(self._selected_home_or_current(), auto_search=False),
        )

        ch_row.Add(self.channel_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        ch_row.Add(ch_wrap, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        ch_row.Add(self.btn_pick_channel, 0, wx.ALIGN_CENTER_VERTICAL)
        self.channel_panel.SetSizer(ch_row)
        self.channel_panel.Hide()
        search_sizer.Add(self.channel_panel, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP | wx.BOTTOM, 8)

        self.search_panel.SetSizer(search_sizer)
        self.search_panel.Hide()
        main_sizer.Add(self.search_panel, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)

        # --- Slim Studio Top Bar (hanya nama aplikasi & tombol cari di kanan atas) ---
        self.header_panel = RoundedCardPanel(root, bg_colour=CARD_BG, radius=10, accent_top=True)
        header = wx.BoxSizer(wx.HORIZONTAL)
        self.title_lbl = wx.StaticText(self.header_panel, label=self._t("app_title"))
        self.title_lbl.SetFont(make_font(self.title_lbl, 2, bold=True))
        self.title_lbl.SetForegroundColour(TEXT_PRIMARY)
        header.Add(self.title_lbl, 1, wx.ALIGN_CENTER_VERTICAL | wx.LEFT | wx.TOP | wx.BOTTOM, 7)

        # Top-right search icon button (symbol with MSAA wx.Accessible label so NVDA reads it reliably)
        self.btn_toggle_search = wx.Button(
            self.header_panel,
            label="\U0001F50D",
            size=(36, 30),
            style=wx.BORDER_NONE,
        )
        bind_accessible_label(
            self.btn_toggle_search,
            self._t("search_open_name"),
            self._t("search_open_desc"),
        )
        self._style_control(self.btn_toggle_search, fg=CYAN_ACCENT, bg=CARD_ALT_BG)
        self.btn_toggle_search.SetFont(make_font(self.btn_toggle_search, 1, bold=True))
        self.btn_toggle_search.Bind(wx.EVT_BUTTON, lambda _e: self._toggle_search_box())
        header.Add(self.btn_toggle_search, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        self.header_panel.SetSizer(header)
        main_sizer.Add(self.header_panel, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)

        # --- Beranda (Hanya Menampilkan Hasil Penelusuran, Kosong Saat Awal) ---
        self.results_panel = wx.Panel(root)
        self.results_panel.SetBackgroundColour(DARK_BG)
        self.results_bar = wx.BoxSizer(wx.HORIZONTAL)
        self.home_heading = wx.StaticText(self.results_panel, label="")
        self.home_heading.SetForegroundColour(CYAN_ACCENT)
        self.home_heading.SetFont(make_font(self.home_heading, 1, bold=True))

        self.btn_home_play = wx.Button(self.results_panel, label="Putar Audio", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_home_play.SetName("Putar audio saja untuk lagu terpilih (Enter)")
        self._style_control(self.btn_home_play, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
        self.btn_home_play.SetFont(make_font(self.btn_home_play, 0, bold=True))
        self.btn_home_play.Bind(wx.EVT_BUTTON, lambda _e: self._play_selected_home(audio_only=True))
        self.btn_home_play.Hide()

        self.btn_home_play_video = wx.Button(self.results_panel, label="Putar Video", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_home_play_video.SetName("Putar langsung dengan video untuk lagu terpilih (Alt+Enter)")
        self._style_control(self.btn_home_play_video, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_home_play_video.Bind(wx.EVT_BUTTON, lambda _e: self._play_selected_home(audio_only=False))
        self.btn_home_play_video.Hide()

        self.btn_home_play_all = wx.Button(self.results_panel, label="Putar Semua", size=(-1, 30), style=wx.BORDER_NONE)
        self._style_control(self.btn_home_play_all, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_home_play_all.Bind(wx.EVT_BUTTON, lambda _e: self._play_all_home())
        self.btn_home_play_all.Hide()

        self.btn_home_download = wx.Button(self.results_panel, label="Unduh", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_home_download.SetName("Unduh lagu terpilih (Ctrl+D)")
        self._style_control(self.btn_home_download, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_home_download.Bind(wx.EVT_BUTTON, lambda _e: self._download_selected_home())
        self.btn_home_download.Hide()

        self.btn_home_vocal = wx.Button(self.results_panel, label="Pisahkan Vokal", size=(-1, 30), style=wx.BORDER_NONE)
        self.btn_home_vocal.SetName("Pisahkan vokal dengan AI MVSEP (Alt+V)")
        self._style_control(self.btn_home_vocal, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_home_vocal.Bind(wx.EVT_BUTTON, lambda _e: self._open_vocal_remover(self._selected_home_or_current()))
        self.btn_home_vocal.Hide()

        self.btn_home_close_search = wx.Button(
            self.results_panel,
            label=self._t("btn_close_search"),
            size=(-1, 30),
            style=wx.BORDER_NONE,
        )
        self.btn_home_close_search.SetName("Kosongkan hasil pencarian (Alt+K)")
        self._style_control(self.btn_home_close_search, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        self.btn_home_close_search.Bind(wx.EVT_BUTTON, lambda _e: self._close_search_results())
        self.btn_home_close_search.Hide()

        self.btn_home_focus_channel = wx.Button(
            self.results_panel,
            label=self._t("btn_focus_channel"),
            size=(-1, 30),
            style=wx.BORDER_NONE,
        )
        self.btn_home_focus_channel.SetName("Fokus pencarian pada channel dari lagu yang terpilih")
        self._style_control(self.btn_home_focus_channel, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_home_focus_channel.Bind(
            wx.EVT_BUTTON,
            lambda _e: self._pick_channel_from_song(self._selected_home_or_current(), auto_search=True),
        )
        self.btn_home_focus_channel.Hide()

        self.results_bar.Add(self.home_heading, 1, wx.ALIGN_CENTER_VERTICAL)
        self.results_bar.Add(self.btn_home_close_search, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_focus_channel, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_download, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_vocal, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_play_all, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_play_video, 0, wx.RIGHT, 6)
        self.results_bar.Add(self.btn_home_play, 0)
        self.results_panel.SetSizer(self.results_bar)
        main_sizer.Add(self.results_panel, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)

        self.home_list_card = RoundedCardPanel(root, bg_colour=CARD_BG, radius=12)
        hl_box = wx.BoxSizer(wx.VERTICAL)
        self.home_list = wx.ListBox(self.home_list_card, style=wx.LB_SINGLE | wx.BORDER_NONE)
        self.home_list.SetName("Hasil penelusuran musik. Tekan Enter untuk audio saja, atau Alt+Enter untuk video.")
        self._style_control(self.home_list, fg=TEXT_PRIMARY, bg=CARD_BG)
        self.home_list.SetFont(make_font(self.home_list, 1))
        self.home_list.Bind(wx.EVT_LISTBOX_DCLICK, lambda _e: self._play_selected_home(audio_only=True))
        self.home_list.Bind(wx.EVT_KEY_DOWN, lambda e: self._on_song_list_key(e, lambda: self._play_selected_home(audio_only=not e.AltDown())))
        hl_box.Add(self.home_list, 1, wx.EXPAND | wx.ALL, 8)
        self.home_list_card.SetSizer(hl_box)
        main_sizer.Add(self.home_list_card, 1, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP | wx.BOTTOM, 12)

        # --- Embedded Video Display inside App (hidden while audio-only) ---
        self.video_container = RoundedCardPanel(root, bg_colour=CARD_BG, radius=12)
        video_box = wx.BoxSizer(wx.VERTICAL)

        self.video_panel = wx.Panel(self.video_container, size=(-1, 220))
        self.video_panel.SetName("Tampilan video di dalam aplikasi (Alt+F untuk layar penuh)")
        self.video_panel.SetBackgroundColour(wx.Colour(0, 0, 0))
        video_box.Add(self.video_panel, 1, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)

        video_ctrl_row = wx.BoxSizer(wx.HORIZONTAL)
        self.btn_close_video = wx.Button(
            self.video_container,
            label="Tutup Video & Berhenti (Esc)",
            size=(-1, 30),
            style=wx.BORDER_NONE,
        )
        self.btn_close_video.SetName("Tutup tampilan video dan hentikan pemutaran (Escape)")
        self._style_control(self.btn_close_video, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_close_video.Bind(wx.EVT_BUTTON, lambda _e: self._close_video_and_stop())

        self.btn_video_fullscreen = wx.Button(
            self.video_container,
            label="Layar Penuh (Alt+F)",
            size=(-1, 30),
            style=wx.BORDER_NONE,
        )
        self.btn_video_fullscreen.SetName("Aktifkan atau perkecil layar penuh video (Alt+F)")
        self._style_control(self.btn_video_fullscreen, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_video_fullscreen.Bind(wx.EVT_BUTTON, lambda _e: self._toggle_video_fullscreen())

        video_ctrl_row.AddStretchSpacer(1)
        video_ctrl_row.Add(self.btn_close_video, 0, wx.RIGHT, 8)
        video_ctrl_row.Add(self.btn_video_fullscreen, 0)
        video_box.Add(video_ctrl_row, 0, wx.EXPAND | wx.ALL, 8)

        self.video_container.SetSizer(video_box)
        self.video_container.Hide()
        self._video_sizer_item = main_sizer.Add(
            self.video_container, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 12
        )
        set_wid = getattr(self.controller.engine, "set_video_window_id", None)
        if callable(set_wid):
            set_wid(int(self.video_panel.GetHandle()))

        # --- Bottom Studio Mini-Player, Transport, Volume & Pitch on Beranda ---
        self.transport_panel = RoundedCardPanel(root, bg_colour=CARD_BG, radius=12)
        transport_panel = self.transport_panel
        t_sizer = wx.BoxSizer(wx.VERTICAL)

        info_row = wx.BoxSizer(wx.HORIZONTAL)
        self.status_badge_lbl = wx.StaticText(transport_panel, label=self._t("badge_ready"), style=wx.ALIGN_CENTER)
        self.status_badge_lbl.SetForegroundColour(CYAN_ACCENT)
        self.status_badge_lbl.SetBackgroundColour(CARD_ALT_BG)
        self.status_badge_lbl.SetFont(make_font(self.status_badge_lbl, -1, bold=True))

        self.now_playing_lbl = wx.StaticText(transport_panel, label="Belum ada lagu diputar")
        self.now_playing_lbl.SetName("Status lagu saat ini")
        self.now_playing_lbl.SetForegroundColour(TEXT_PRIMARY)
        self.now_playing_lbl.SetFont(make_font(self.now_playing_lbl, 1, bold=True))

        self.time_lbl = wx.StaticText(transport_panel, label="00:00 / 00:00")
        self.time_lbl.SetForegroundColour(CYAN_ACCENT)
        self.time_lbl.SetFont(make_font(self.time_lbl, 0, bold=True))

        info_row.Add(self.status_badge_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        info_row.Add(self.now_playing_lbl, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        info_row.Add(self.time_lbl, 0, wx.ALIGN_CENTER_VERTICAL)
        t_sizer.Add(info_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 14)

        self.seek_slider = wx.Slider(transport_panel, value=0, minValue=0, maxValue=1000)
        self.seek_slider.SetBackgroundColour(CARD_BG)
        self.seek_slider.SetName("Penggeser posisi lagu")
        self.seek_slider.Bind(wx.EVT_SCROLL_THUMBTRACK, lambda _e: setattr(self, "_is_seeking", True))
        self.seek_slider.Bind(wx.EVT_SCROLL_THUMBRELEASE, self._on_seek_release)
        t_sizer.Add(self.seek_slider, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)

        btn_row = wx.BoxSizer(wx.HORIZONTAL)
        controls = [
            ("\u23EE", "tr_prev_acc", "tr_prev_mini", lambda _e: self.controller.play_previous()),
            ("\u23EA", "tr_rew_acc", "tr_rew_mini", lambda _e: self.controller.seek_relative(-10)),
            ("\u25B6", "tr_play_acc", "tr_play_mini", lambda _e: self._toggle_play_or_start_selected()),
            ("\u23E9", "tr_fwd_acc", "tr_fwd_mini", lambda _e: self.controller.seek_relative(10)),
            ("\u23ED", "tr_next_acc", "tr_next_mini", lambda _e: self.controller.play_next()),
            ("\U0001F500", "tr_shuffle_off", "tr_shuffle_mini", lambda _e: self._toggle_shuffle()),
            ("\U0001F501", "tr_repeat_off", "tr_repeat_mini", lambda _e: self._cycle_repeat()),
            ("\u23F1", "tr_pos_acc", "tr_pos_mini", lambda _e: self.controller.announce_current_status()),
        ]
        self.transport_buttons = {}
        self.transport_mini_labels = {}
        sym_font = make_font(transport_panel, 2, bold=True)
        mini_font = make_font(transport_panel, -2)

        for idx, (symbol, acc_key, mini_key, handler) in enumerate(controls):
            col = wx.BoxSizer(wx.VERTICAL)
            btn = wx.Button(transport_panel, label=symbol, size=(50, 36), style=wx.BORDER_NONE)
            btn.SetFont(sym_font)
            acc_text = self._t(acc_key)
            bind_accessible_label(btn, acc_text, acc_text)
            if idx == 2:
                self._style_control(btn, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
            else:
                self._style_control(btn, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
            btn.Bind(wx.EVT_BUTTON, handler)

            mini_lbl = wx.StaticText(transport_panel, label=self._t(mini_key))
            mini_lbl.SetFont(mini_font)
            mini_lbl.SetForegroundColour(TEXT_SECONDARY)

            col.Add(btn, 0, wx.ALIGN_CENTER_HORIZONTAL)
            col.Add(mini_lbl, 0, wx.ALIGN_CENTER_HORIZONTAL | wx.TOP, 3)
            btn_row.Add(col, 0, wx.RIGHT, 10)
            self.transport_buttons[idx] = btn
            self.transport_mini_labels[idx] = mini_lbl

        self.btn_play_pause = self.transport_buttons[2]
        self.btn_shuffle = self.transport_buttons[5]
        self.btn_repeat = self.transport_buttons[6]

        t_sizer.Add(btn_row, 0, wx.TOP | wx.BOTTOM | wx.ALIGN_CENTER_HORIZONTAL, 10)
        t_sizer.Add(HairlineDivider(transport_panel), 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 10)

        # --- Volume Aplikasi (0% - 200%) & Atur Nada (di menu pemutaran Beranda) ---
        dsp_row = wx.BoxSizer(wx.HORIZONTAL)
        self.vol_lbl = wx.StaticText(transport_panel, label=self._t("lbl_volume"))
        self.vol_lbl.SetForegroundColour(CYAN_ACCENT)
        self.vol_lbl.SetFont(make_font(self.vol_lbl, 0, bold=True))
        self.btn_vol_down = wx.Button(transport_panel, label="-10%", size=(52, 28), style=wx.BORDER_NONE)
        self.btn_vol_down.SetName("Turunkan volume aplikasi 10 persen (Ctrl+Panah Bawah)")
        self._style_control(self.btn_vol_down, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.btn_vol_down.Bind(wx.EVT_BUTTON, lambda _e: self.controller.adjust_volume(-10))

        self.volume_slider = wx.Slider(
            transport_panel,
            value=self.controller.config.settings.volume_percent,
            minValue=0,
            maxValue=200,
        )
        self.volume_slider.SetBackgroundColour(CARD_BG)
        self.volume_slider.SetName("Volume aplikasi 0 sampai 200 persen")
        self.volume_slider.Bind(wx.EVT_SLIDER, lambda e: self._on_volume_slider(e.GetInt()))

        self.btn_vol_up = wx.Button(transport_panel, label="+10%", size=(52, 28), style=wx.BORDER_NONE)
        self.btn_vol_up.SetName("Naikkan volume aplikasi 10 persen (Ctrl+Panah Atas)")
        self._style_control(self.btn_vol_up, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.btn_vol_up.Bind(wx.EVT_BUTTON, lambda _e: self.controller.adjust_volume(10))

        self.volume_val_lbl = wx.StaticText(transport_panel, label="100%", size=(46, -1))
        self.volume_val_lbl.SetForegroundColour(TEXT_PRIMARY)
        self.volume_val_lbl.SetFont(make_font(self.volume_val_lbl, 0, bold=True))

        self.pitch_lbl = wx.StaticText(transport_panel, label=self._t("lbl_pitch"))
        self.pitch_lbl.SetForegroundColour(CYAN_ACCENT)
        self.pitch_lbl.SetFont(make_font(self.pitch_lbl, 0, bold=True))
        self.btn_pitch_down = wx.Button(transport_panel, label="-0.5", size=(50, 28), style=wx.BORDER_NONE)
        self.btn_pitch_down.SetName("Turunkan nada setengah semitone (Ctrl+Shift+Panah Bawah)")
        self._style_control(self.btn_pitch_down, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.btn_pitch_down.Bind(wx.EVT_BUTTON, lambda _e: self.controller.adjust_pitch(-0.5))

        self.pitch_slider = wx.Slider(
            transport_panel,
            value=int(round(self.controller.config.settings.pitch_semitones * 2)),
            minValue=-12,
            maxValue=12,
        )
        self.pitch_slider.SetBackgroundColour(CARD_BG)
        self.pitch_slider.SetName("Penggeser atur nada musik")
        self.pitch_slider.Bind(wx.EVT_SLIDER, lambda e: self._on_pitch_slider(e.GetInt()))

        self.btn_pitch_up = wx.Button(transport_panel, label="+0.5", size=(50, 28), style=wx.BORDER_NONE)
        self.btn_pitch_up.SetName("Naikkan nada setengah semitone (Ctrl+Shift+Panah Atas)")
        self._style_control(self.btn_pitch_up, fg=TEXT_PRIMARY, bg=CARD_ALT_BG)
        self.btn_pitch_up.Bind(wx.EVT_BUTTON, lambda _e: self.controller.adjust_pitch(0.5))

        self.pitch_val_lbl = wx.StaticText(transport_panel, label="+0.0 st", size=(58, -1))
        self.pitch_val_lbl.SetForegroundColour(TEXT_PRIMARY)
        self.pitch_val_lbl.SetFont(make_font(self.pitch_val_lbl, 0, bold=True))

        self.btn_reset_dsp = wx.Button(transport_panel, label=self._t("btn_reset_audio"), size=(-1, 28), style=wx.BORDER_NONE)
        self.btn_reset_dsp.SetName("Reset volume ke 100 persen dan nada ke normal")
        self._style_control(self.btn_reset_dsp, fg=TEXT_SECONDARY, bg=CARD_ALT_BG)
        self.btn_reset_dsp.Bind(wx.EVT_BUTTON, lambda _e: self.controller.reset_dsp())

        dsp_row.Add(self.vol_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 6)
        dsp_row.Add(self.btn_vol_down, 0, wx.RIGHT, 4)
        dsp_row.Add(self.volume_slider, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 4)
        dsp_row.Add(self.btn_vol_up, 0, wx.RIGHT, 4)
        dsp_row.Add(self.volume_val_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 14)
        dsp_row.Add(self.pitch_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 6)
        dsp_row.Add(self.btn_pitch_down, 0, wx.RIGHT, 4)
        dsp_row.Add(self.pitch_slider, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 4)
        dsp_row.Add(self.btn_pitch_up, 0, wx.RIGHT, 4)
        dsp_row.Add(self.pitch_val_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        dsp_row.Add(self.btn_reset_dsp, 0, wx.ALIGN_CENTER_VERTICAL)
        t_sizer.Add(dsp_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 14)

        transport_panel.SetSizer(t_sizer)
        main_sizer.Add(transport_panel, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 14)

        self.status_bar = self.CreateStatusBar()
        self.status_bar.SetStatusText("Ctrl+F: Cari | Ctrl+O: Pengaturan | Enter: Audio | Alt+Enter: Video | Alt+F: Layar Penuh")
        root.SetDropTarget(_MediaFileDropTarget(self.open_local_files))
        root.SetSizer(main_sizer)
        self._main_root = root
        self._main_sizer = main_sizer

    def _bind_shortcuts(self) -> None:
        ids = [wx.NewIdRef() for _ in range(18)]
        entries = [
            (wx.ACCEL_CTRL, ord("O"), ids[0]),
            (wx.ACCEL_CTRL, ord("F"), ids[1]),
            (wx.ACCEL_CTRL, ord("P"), ids[2]),
            (wx.ACCEL_ALT, wx.WXK_LEFT, ids[3]),
            (wx.ACCEL_ALT, wx.WXK_RIGHT, ids[4]),
            (wx.ACCEL_CTRL, wx.WXK_LEFT, ids[5]),
            (wx.ACCEL_CTRL, wx.WXK_RIGHT, ids[6]),
            (wx.ACCEL_CTRL, wx.WXK_UP, ids[7]),
            (wx.ACCEL_CTRL, wx.WXK_DOWN, ids[8]),
            (wx.ACCEL_CTRL | wx.ACCEL_SHIFT, wx.WXK_UP, ids[9]),
            (wx.ACCEL_CTRL | wx.ACCEL_SHIFT, wx.WXK_DOWN, ids[10]),
            (wx.ACCEL_CTRL, ord("T"), ids[11]),
            (wx.ACCEL_CTRL, ord("D"), ids[12]),
            (wx.ACCEL_ALT, ord("V"), ids[13]),
            (wx.ACCEL_ALT, ord("F"), ids[14]),
            (wx.ACCEL_NORMAL, wx.WXK_F1, ids[15]),
            (wx.ACCEL_ALT, ord("K"), ids[16]),
            (wx.ACCEL_CTRL, ord("B"), ids[17]),
        ]
        self.Bind(wx.EVT_MENU, lambda _e: self._open_settings_dialog(), id=ids[0])
        self.Bind(wx.EVT_MENU, lambda _e: self._toggle_search_box(), id=ids[1])
        self.Bind(wx.EVT_MENU, lambda _e: self._toggle_play_or_start_selected(), id=ids[2])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.seek_relative(-10), id=ids[3])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.seek_relative(10), id=ids[4])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.play_previous(), id=ids[5])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.play_next(), id=ids[6])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.adjust_volume(10), id=ids[7])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.adjust_volume(-10), id=ids[8])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.adjust_pitch(0.5), id=ids[9])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.adjust_pitch(-0.5), id=ids[10])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.announce_current_status(), id=ids[11])
        self.Bind(wx.EVT_MENU, lambda _e: self._download_selected_home(), id=ids[12])
        self.Bind(wx.EVT_MENU, lambda _e: self._open_vocal_remover(self._selected_home_or_current()), id=ids[13])
        self.Bind(wx.EVT_MENU, lambda _e: self._toggle_video_fullscreen(), id=ids[14])
        self.Bind(wx.EVT_MENU, lambda _e: self._show_user_guide_dialog(), id=ids[15])
        self.Bind(wx.EVT_MENU, lambda _e: self._close_search_results(), id=ids[16])
        self.Bind(wx.EVT_MENU, lambda _e: self._open_local_file_dialog(), id=ids[17])
        self.SetAcceleratorTable(wx.AcceleratorTable(entries))

    # --- Settings, User Guide & About Dialogs ---

    def _open_settings_dialog(self) -> None:
        dlg = SettingsDialog(self, self.controller)
        self._settings_dialog = dlg
        dlg.ShowModal()
        self._settings_dialog = None
        dlg.Destroy()
        self._refresh_dsp_ui()

    def _show_user_guide_dialog(self) -> None:
        dlg = UserGuideDialog(self, lang=self._lang())
        self.controller.announcer.announce(self._t("guide_title"))
        dlg.ShowModal()
        dlg.Destroy()

    def _show_about_dialog(self) -> None:
        lang = self._lang()
        msg = (
            f"{tr(lang, 'app_title')} (Windows)\n"
            f"Versi: v{APP_VERSION_WINDOWS}\n\n"
            f"{tr(lang, 'app_subtitle')}.\n\n"
            f"{tr(lang, 'guide_body')}"
        )
        wx.MessageBox(msg, tr(lang, "about_title"), wx.OK | wx.ICON_INFORMATION, parent=self)

    # --- Search & History ---

    def _change_language(self, lang_code: str) -> None:
        normalized = self.controller.set_language(lang_code)
        if normalized in self.lang_menu_items:
            self.lang_menu_items[normalized].Check(True)
        self._apply_language()

    def _apply_language(self) -> None:
        lang = self._lang()
        self.SetTitle(tr(lang, "window_title"))
        self.title_lbl.SetLabel(tr(lang, "app_title"))

        # Menu Bar labels (3 menus: Pengaturan, Unduh dan Vokal, Bantuan)
        mb = self._menu_bar
        mb.SetMenuLabel(0, tr(lang, "menu_settings"))
        mb.SetMenuLabel(1, tr(lang, "menu_tools"))
        mb.SetMenuLabel(2, tr(lang, "menu_help"))
        self.mi_settings.SetItemLabel(tr(lang, "mi_settings"))
        self.mi_language_sub.SetItemLabel(tr(lang, "mi_language"))
        self.mi_exit.SetItemLabel(tr(lang, "mi_exit"))
        self.mi_open_local.SetItemLabel(tr(lang, "mi_open_local"))
        self.mi_download.SetItemLabel(tr(lang, "mi_download"))
        self.mi_vocal.SetItemLabel(tr(lang, "mi_vocal"))
        self.mi_user_guide.SetItemLabel(tr(lang, "mi_user_guide"))
        self.mi_check_update.SetItemLabel(tr(lang, "mi_check_update"))
        self.mi_about.SetItemLabel(tr(lang, "mi_about"))

        # Search & Home
        if self.search_panel.IsShown():
            bind_accessible_label(
                self.btn_toggle_search,
                tr(lang, "search_close_name"),
                tr(lang, "search_close_desc"),
            )
        else:
            bind_accessible_label(
                self.btn_toggle_search,
                tr(lang, "search_open_name"),
                tr(lang, "search_open_desc"),
            )
        self.search_input.SetHint(tr(lang, "search_hint"))
        prev_filter_idx = max(0, self.filter_choice.GetSelection())
        self.filter_choice.Set(
            [
                tr(lang, "filter_relevance"),
                tr(lang, "filter_newest"),
                tr(lang, "filter_views"),
                tr(lang, "filter_channel"),
            ]
        )
        self.filter_choice.SetSelection(min(prev_filter_idx, 3))
        self.filter_choice.SetName(tr(lang, "filter_acc"))
        self.channel_lbl.SetLabel(tr(lang, "channel_lbl"))
        self.channel_input.SetHint(tr(lang, "channel_hint"))
        self.channel_input.SetName(tr(lang, "channel_hint"))
        self.btn_pick_channel.SetLabel(tr(lang, "btn_pick_channel"))
        self.btn_confirm_search.SetLabel(tr(lang, "btn_search"))
        self.btn_voice_search.SetLabel(tr(lang, "btn_voice"))
        self.btn_clear_input.SetLabel(tr(lang, "btn_clear_text"))
        self.btn_clear_search_results.SetLabel(tr(lang, "btn_close_search"))
        self.btn_home_play.SetLabel(tr(lang, "btn_play_audio"))
        self.btn_home_play_video.SetLabel(tr(lang, "btn_play_video"))
        self.btn_home_play_all.SetLabel(tr(lang, "btn_play_all"))
        self.btn_home_download.SetLabel(tr(lang, "btn_download"))
        self.btn_home_vocal.SetLabel(tr(lang, "btn_vocal"))
        self.btn_home_focus_channel.SetLabel(tr(lang, "btn_focus_channel"))
        self.btn_home_close_search.SetLabel(tr(lang, "btn_close_search"))
        self.home_list.SetName(tr(lang, "home_list_acc"))

        # Transport mini labels & DSP
        mini_keys = (
            "tr_prev_mini",
            "tr_rew_mini",
            "tr_play_mini",
            "tr_fwd_mini",
            "tr_next_mini",
            "tr_shuffle_mini",
            "tr_repeat_mini",
            "tr_pos_mini",
        )
        for idx, mkey in enumerate(mini_keys):
            if idx in self.transport_mini_labels:
                self.transport_mini_labels[idx].SetLabel(tr(lang, mkey))
        acc_keys = (
            "tr_prev_acc",
            "tr_rew_acc",
            "tr_play_acc",
            "tr_fwd_acc",
            "tr_next_acc",
            "tr_shuffle_off",
            "tr_repeat_off",
            "tr_pos_acc",
        )
        for idx, akey in enumerate(acc_keys):
            if idx in self.transport_buttons:
                bind_accessible_label(self.transport_buttons[idx], tr(lang, akey), tr(lang, akey))

        self.vol_lbl.SetLabel(tr(lang, "lbl_volume"))
        self.pitch_lbl.SetLabel(tr(lang, "lbl_pitch"))
        self.btn_reset_dsp.SetLabel(tr(lang, "btn_reset_audio"))
        self.btn_close_video.SetLabel(tr(lang, "btn_close_video"))
        self.btn_video_fullscreen.SetLabel(
            tr(lang, "btn_exit_fullscreen") if self._is_video_fullscreen else tr(lang, "btn_fullscreen")
        )
        self._refresh_transport_ui()
        self._show_status_message(tr(lang, "status_ready"))
        self._main_root.Layout()

    def _toggle_search_box(self) -> None:
        if self.search_panel.IsShown():
            self.search_panel.Hide()
            self.btn_toggle_search.SetLabel("\U0001F50D")
            bind_accessible_label(
                self.btn_toggle_search,
                self._t("search_open_name"),
                self._t("search_open_desc"),
            )
        else:
            self.search_panel.Show()
            self.btn_toggle_search.SetLabel("\u2715")
            bind_accessible_label(
                self.btn_toggle_search,
                self._t("search_close_name"),
                self._t("search_close_desc"),
            )
            self.search_input.SetFocus()
            self.controller.announcer.announce("Kotak pencarian dibuka")
        self._main_root.Layout()

    def _clear_search_input(self) -> None:
        self.search_input.SetValue("")
        self.search_input.SetFocus()

    def _active_search_filter(self) -> str:
        idx = self.filter_choice.GetSelection()
        if 0 <= idx < len(self._search_filter_keys):
            return self._search_filter_keys[idx]
        return SEARCH_FILTER_RELEVANCE

    def _on_search_filter_changed(self) -> None:
        key = self._active_search_filter()
        is_ch = key == SEARCH_FILTER_CHANNEL
        if is_ch:
            self.channel_panel.Show()
            if not self.channel_input.GetValue().strip():
                song = self._selected_home_or_current()
                if song and song.artist and song.artist != "YouTube":
                    self._focused_channel_id = song.channel_id or ""
                    self._focused_channel_label = song.artist
                    self.channel_input.SetValue(song.artist)
        else:
            self.channel_panel.Hide()
        label = self.filter_choice.GetStringSelection()
        self.controller.announcer.announce(label)
        self._main_root.Layout()
        if is_ch and self.search_panel.IsShown() and not self.channel_input.GetValue().strip():
            self.channel_input.SetFocus()

    def _on_channel_text_edited(self) -> None:
        if self.channel_input.GetValue().strip() != self._focused_channel_label:
            self._focused_channel_id = ""

    def _pick_channel_from_song(self, song: Optional[Song], auto_search: bool = False) -> None:
        if not song or not song.artist:
            self.controller.announcer.announce("Pilih lagu terlebih dahulu untuk memfokuskan channel")
            return
        self._focused_channel_id = song.channel_id or ""
        self._focused_channel_label = song.artist
        ch_idx = self._search_filter_keys.index(SEARCH_FILTER_CHANNEL)
        self.filter_choice.SetSelection(ch_idx)
        self.channel_input.SetValue(song.artist)
        self.channel_panel.Show()
        if not self.search_panel.IsShown():
            self._toggle_search_box()
        self._main_root.Layout()
        if auto_search:
            self._confirm_search(explicit_query=self.search_input.GetValue().strip())
        else:
            self.controller.announcer.announce(f"Fokus channel diset ke {song.artist}")

    def _confirm_search(self, explicit_query: Optional[str] = None) -> None:
        query = (explicit_query if explicit_query is not None else self.search_input.GetValue()).strip()
        sort_filter = self._active_search_filter()
        ch_q = self.channel_input.GetValue().strip() if sort_filter == SEARCH_FILTER_CHANNEL else ""
        ch_id = (
            self._focused_channel_id
            if (sort_filter == SEARCH_FILTER_CHANNEL and ch_q == self._focused_channel_label)
            else ""
        )
        if sort_filter == SEARCH_FILTER_CHANNEL:
            if not ch_q and not query:
                self.controller.announcer.announce("Ketik nama channel atau kata kunci terlebih dahulu")
                self.channel_input.SetFocus()
                return
            if not ch_q:
                ch_q = query
                query = ""
        elif not query:
            self.controller.announcer.announce("Ketik kata kunci pencarian terlebih dahulu")
            return

        display_label = query or ch_q
        self._show_status_message(f"Mencari '{display_label}'...")

        def worker() -> None:
            songs = self.controller.youtube.search(
                query,
                max_results=25,
                sort_filter=sort_filter,
                channel_query=ch_q,
                channel_id=ch_id,
            )
            wx.CallAfter(self._on_search_completed, display_label, songs, sort_filter, ch_q)

        threading.Thread(target=worker, daemon=True).start()

    def _on_search_completed(
        self,
        query: str,
        songs: List[Song],
        sort_filter: str = SEARCH_FILTER_RELEVANCE,
        channel_query: str = "",
    ) -> None:
        if songs:
            self._search_results = songs
            if sort_filter == SEARCH_FILTER_CHANNEL and channel_query:
                hdr_prefix = f'Channel "{channel_query}"'
            elif sort_filter == SEARCH_FILTER_NEWEST:
                hdr_prefix = f'Terbaru "{query}"'
            elif sort_filter == SEARCH_FILTER_VIEWS:
                hdr_prefix = f'Terpopuler "{query}"'
            else:
                hdr_prefix = f'Hasil "{query}"'
            self.home_heading.SetLabel(f"{hdr_prefix} ({len(songs)})")
            self.btn_home_close_search.Show()
            self.btn_clear_search_results.Enable(True)
            self.btn_home_focus_channel.Show()
            self.btn_home_download.Show()
            self.btn_home_vocal.Show()
            self.btn_home_play_all.Show()
            self.btn_home_play_video.Show()
            self.btn_home_play.Show()
            self.home_list.Set([f"{s.title} - {s.artist} ({s.duration})" for s in songs])
            self.home_list.SetSelection(0)
            self.home_list.SetFocus()
            self._show_status_message(
                f"Ditemukan {len(songs)} lagu untuk {query}. Tekan Enter untuk audio saja atau Alt+Enter untuk video."
            )
            self.controller.announcer.announce(f"Ditemukan {len(songs)} lagu")
        else:
            self._show_status_message(f"Tidak ada hasil untuk '{query}'")
            self.controller.announcer.announce("Lagu tidak ditemukan")
        self._main_root.Layout()

    def _close_search_results(self) -> None:
        self._search_results = []
        self.home_heading.SetLabel("")
        self.btn_home_close_search.Hide()
        self.btn_home_focus_channel.Hide()
        self.btn_home_download.Hide()
        self.btn_home_vocal.Hide()
        self.btn_home_play_all.Hide()
        self.btn_home_play_video.Hide()
        self.btn_home_play.Hide()
        self.btn_clear_search_results.Enable(False)
        self.home_list.Set([])
        self._show_status_message("Hasil pencarian dikosongkan.")
        self.controller.announcer.announce("Hasil pencarian dikosongkan")
        self._main_root.Layout()

    def _start_voice_search(self) -> None:
        self._show_status_message("Mendengarkan suara (bicara ke mikrofon)...")
        self.controller.announcer.announce("Silakan ucapkan judul lagu atau penyanyi")

        ps_script = (
            "Add-Type -AssemblyName System.Speech; "
            "$rec = New-Object System.Speech.Recognition.SpeechRecognitionEngine; "
            "$rec.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar)); "
            "$rec.SetInputToDefaultAudioDevice(); "
            "$res = $rec.Recognize([TimeSpan]::FromSeconds(6)); "
            "if ($res) { Write-Output $res.Text }"
        )

        def worker() -> None:
            try:
                proc = subprocess.run(
                    ["powershell", "-NoProfile", "-Command", ps_script],
                    capture_output=True,
                    text=True,
                    timeout=10,
                )
                spoken = proc.stdout.strip()
                wx.CallAfter(self._on_voice_result, spoken)
            except Exception:
                wx.CallAfter(self._on_voice_result, "")

        threading.Thread(target=worker, daemon=True).start()

    def _on_voice_result(self, spoken: str) -> None:
        if spoken:
            self.search_input.SetValue(spoken)
            self._confirm_search(explicit_query=spoken)
        else:
            self._show_status_message("Penelusuran suara tidak menangkap ucapan atau mikrofon belum tersedia.")
            self.controller.announcer.announce("Suara tidak dikenali")

    # --- Home Search Results Playback / Download / Vocal Remover ---

    def _selected_home_or_current(self) -> Optional[Song]:
        idx = self.home_list.GetSelection()
        if 0 <= idx < len(self._search_results):
            return self._search_results[idx]
        return self.controller.queue.current_song

    def _play_selected_home(self, audio_only: Optional[bool] = True) -> None:
        idx = self.home_list.GetSelection()
        if idx == wx.NOT_FOUND and self._search_results:
            idx = 0
            self.home_list.SetSelection(0)
        if 0 <= idx < len(self._search_results):
            song = self._search_results[idx]
            mode_lbl = "audio" if (audio_only is not False) else "video"
            self._show_status_message(f"Memuat {mode_lbl}: {song.title}...")
            self.controller.play_queue(self._search_results, start_index=idx, audio_only=audio_only)

    def _toggle_play_or_start_selected(self) -> None:
        if self.controller.queue.current_song is None and self._search_results:
            self._play_selected_home(audio_only=True)
        else:
            self.controller.toggle_play_pause()

    def _play_all_home(self) -> None:
        if self._search_results:
            self.controller.play_queue(self._search_results, start_index=0)

    def _download_selected_home(self) -> None:
        song = self._selected_home_or_current()
        if not song or song.is_local:
            self._show_status_message("Pilih lagu YouTube hasil penelusuran yang ingin diunduh.")
            return
        option = self.controller.get_preferred_download_option()
        if self._active_download_dlg:
            try:
                self._active_download_dlg.close_safely()
            except Exception:
                pass
            self._active_download_dlg = None
        dlg = DownloadProgressDialog(self, song, option.label, lang=self._lang())
        self._active_download_dlg = dlg
        dlg.Show()
        self._start_download_worker(song, option, progress_dlg=dlg)

    def _start_download_worker(
        self,
        song: Song,
        option,
        progress_dlg: Optional[DownloadProgressDialog] = None,
    ) -> None:
        last_bucket = [-1]
        self._show_status_message(f"Mengunduh {song.title} ({option.label})...")
        self.controller.announcer.announce(f"Mulai mengunduh {song.title}, format {option.label}")

        def on_prog(pct: int, msg: str) -> None:
            bucket = max(0, min(100, int(pct))) // 25
            announce_bucket = bucket > last_bucket[0] and pct > 0
            if announce_bucket:
                last_bucket[0] = bucket
            wx.CallAfter(self._on_download_progress, song, pct, msg, progress_dlg, announce_bucket)

        def worker() -> None:
            try:
                path = self.controller.downloader.download_song(
                    song=song,
                    option=option,
                    on_progress=on_prog,
                )
                wx.CallAfter(self._on_download_finished, song, path, progress_dlg)
            except Exception as exc:
                wx.CallAfter(self._on_download_failed, song, str(exc), progress_dlg)

        threading.Thread(target=worker, daemon=True).start()

    def _on_download_progress(
        self,
        song: Song,
        pct: int,
        msg: str,
        progress_dlg: Optional[DownloadProgressDialog],
        announce_bucket: bool = False,
    ) -> None:
        if not self:
            return
        self._show_status_message(f"{song.title} ({pct}%): {msg}")
        if progress_dlg:
            try:
                progress_dlg.update_progress(pct, msg)
            except Exception:
                pass
        if announce_bucket and 0 < pct < 100:
            self.controller.announcer.announce(f"Mengunduh {pct} persen")

    def _on_download_finished(
        self,
        song: Song,
        path: Path,
        progress_dlg: Optional[DownloadProgressDialog] = None,
    ) -> None:
        if not self:
            return
        if progress_dlg:
            try:
                progress_dlg.update_progress(100, "Selesai")
                progress_dlg.close_safely()
            except Exception:
                pass
        if progress_dlg is self._active_download_dlg:
            self._active_download_dlg = None
        self._show_status_message(f"Unduhan selesai: {path}")
        self.controller.announcer.announce(f"Unduhan selesai, {song.title}")

    def _on_download_failed(
        self,
        song: Song,
        error: str,
        progress_dlg: Optional[DownloadProgressDialog] = None,
    ) -> None:
        if not self:
            return
        if progress_dlg:
            try:
                progress_dlg.close_safely()
            except Exception:
                pass
        if progress_dlg is self._active_download_dlg:
            self._active_download_dlg = None
        self._show_status_message(f"Gagal unduh {song.title}: {error}")
        self.controller.announcer.announce(f"Unduhan gagal, {error}")

    def _focus_window(self) -> None:
        if not self:
            return
        if self.IsIconized():
            self.Iconize(False)
        if not self.IsShown():
            self.Show()
        self.Raise()

    def _open_local_file_dialog(self) -> None:
        wildcard = (
            "Media Audio & Video (*.mp3;*.wav;*.flac;*.m4a;*.ogg;*.opus;*.aac;*.wma;*.mp4;*.mkv;*.webm;*.mov;*.avi)|"
            "*.mp3;*.wav;*.flac;*.m4a;*.ogg;*.opus;*.aac;*.wma;*.mp4;*.mkv;*.webm;*.mov;*.avi|"
            "Semua File (*.*)|*.*"
        )
        dlg = wx.FileDialog(
            self,
            "Pilih file audio atau video di komputer",
            wildcard=wildcard,
            style=wx.FD_OPEN | wx.FD_FILE_MUST_EXIST | wx.FD_MULTIPLE,
        )
        try:
            if dlg.ShowModal() == wx.ID_OK:
                self.open_local_files(dlg.GetPaths())
        finally:
            dlg.Destroy()

    def open_local_files(self, file_paths) -> List[Song]:
        songs = self.controller.open_local_files(file_paths)
        if not songs:
            self._show_status_message("Tidak ada file media yang didukung.")
            return []
        self._search_results = songs
        self.home_heading.SetLabel(f"File Komputer ({len(songs)})")
        self.btn_home_close_search.Show()
        self.btn_clear_search_results.Enable(True)
        self.btn_home_focus_channel.Hide()
        self.btn_home_download.Hide()
        self.btn_home_vocal.Show()
        self.btn_home_play_all.Show()
        self.btn_home_play_video.Show()
        self.btn_home_play.Show()
        self.home_list.Set([f"{s.title} - {s.artist} ({s.duration})" for s in songs])
        self.home_list.SetSelection(0)
        self.home_list.SetFocus()
        self._focus_window()
        self._show_status_message(f"Memutar file komputer: {songs[0].title}")
        self._main_root.Layout()
        return songs

    def _open_vocal_remover(self, song: Optional[Song]) -> None:
        target = song or self.controller.queue.current_song
        if not target:
            self._show_status_message("Cari dan pilih lagu terlebih dahulu untuk memisahkan vokal.")
            return
        if self._active_vocal_dlg:
            try:
                if self._active_vocal_dlg._is_running or self._active_vocal_dlg.song.title == target.title:
                    self._active_vocal_dlg.Show()
                    self._active_vocal_dlg.Raise()
                    self._active_vocal_dlg.announce_dialog_status()
                    return
                self._active_vocal_dlg.close_safely()
            except Exception:
                pass
            self._active_vocal_dlg = None

        dlg = VocalRemoverDialog(self, self.controller, target)
        self._active_vocal_dlg = dlg
        dlg.Show()

    # --- Windows Update ---

    def _check_windows_update_async(self, silent: bool = True) -> None:
        if not silent:
            self._show_status_message("Memeriksa pembaruan versi Windows...")

        def worker() -> None:
            try:
                info = check_latest_windows_release(APP_VERSION_WINDOWS)
                wx.CallAfter(self._on_windows_update_checked, info, silent, "")
            except Exception as exc:
                wx.CallAfter(self._on_windows_update_checked, None, silent, str(exc))

        threading.Thread(target=worker, daemon=True).start()

    def _on_windows_update_checked(
        self, info: Optional[WindowsUpdateInfo], silent: bool, error: str
    ) -> None:
        if not self:
            return
        if error:
            if not silent:
                self._show_status_message(f"Gagal memeriksa pembaruan: {error}")
            return
        if info is None:
            if not silent:
                wx.MessageBox(
                    f"Aplikasi Windows sudah menggunakan versi terbaru (v{APP_VERSION_WINDOWS}).",
                    "Pembaruan Windows",
                    wx.OK | wx.ICON_INFORMATION,
                )
            return
        self._show_windows_update_dialog(info)

    def _show_windows_update_dialog(self, info: WindowsUpdateInfo) -> None:
        title = "Pembaruan Wajib Windows!" if info.is_mandatory else "Pembaruan Windows Tersedia"
        mb = f" ({info.size_bytes / (1024 * 1024):.1f} MB)" if info.size_bytes > 0 else ""
        bullets_txt = "\n".join(f"- {b}" for b in info.bullets[:12])
        msg = f"Versi baru Windows v{info.version_name}{mb} tersedia.\n"
        if info.is_mandatory:
            msg += "Versi lama sudah tidak dapat digunakan lagi. Anda wajib memperbarui aplikasi.\n\n"
        if bullets_txt:
            msg += f"Yang baru:\n{bullets_txt}\n\n"
        msg += "Pilih OK untuk mengunduh & memasang sekarang."
        style = wx.OK | wx.ICON_WARNING if info.is_mandatory else (wx.OK | wx.CANCEL | wx.ICON_INFORMATION)
        dlg = wx.MessageDialog(self, msg, title, style=style)
        if not info.is_mandatory:
            dlg.SetOKCancelLabels("Unduh & Pasang", "Nanti")
        else:
            dlg.SetOKLabel("Unduh & Pasang")
        res = dlg.ShowModal()
        dlg.Destroy()
        if res == wx.ID_OK:
            self._download_and_run_windows_update(info)
        elif info.is_mandatory:
            self.Close(True)

    def _download_and_run_windows_update(self, info: WindowsUpdateInfo) -> None:
        self._show_status_message(f"Mengunduh pembaruan v{info.version_name}...")
        progress_dlg = wx.ProgressDialog(
            "Mengunduh Pembaruan Windows",
            f"Mengunduh Aksesibel Music Player v{info.version_name}...",
            maximum=100,
            parent=self,
            style=wx.PD_APP_MODAL | wx.PD_AUTO_HIDE | wx.PD_ELAPSED_TIME | wx.PD_REMAINING_TIME,
        )
        progress_dlg.Show()

        def on_progress(pct: int) -> None:
            clamped = max(0, min(100, int(pct)))
            self._show_status_message(f"Mengunduh pembaruan: {clamped}%")
            if progress_dlg:
                try:
                    progress_dlg.Update(clamped, f"Mengunduh pembaruan v{info.version_name}: {clamped}%")
                except Exception:
                    pass

        def on_done(path: Path) -> None:
            if progress_dlg:
                try:
                    progress_dlg.Destroy()
                except Exception:
                    pass
            self._launch_windows_installer(path)

        def on_error(err: str) -> None:
            if progress_dlg:
                try:
                    progress_dlg.Destroy()
                except Exception:
                    pass
            self._show_status_message(f"Gagal mengunduh pembaruan: {err}")
            wx.MessageBox(f"Gagal mengunduh pembaruan:\n{err}", "Pembaruan Windows", wx.OK | wx.ICON_ERROR)

        def worker() -> None:
            try:
                from windows.core.config import default_app_data_dir

                path = download_windows_installer(
                    info,
                    default_app_data_dir() / "updates",
                    on_progress=lambda pct: wx.CallAfter(on_progress, pct),
                )
                wx.CallAfter(on_done, path)
            except Exception as exc:
                wx.CallAfter(on_error, str(exc))

        threading.Thread(target=worker, daemon=True).start()

    def _launch_windows_installer(self, installer_path: Path) -> None:
        try:
            os.startfile(str(installer_path))
            self.Close(True)
        except Exception as exc:
            self._show_status_message(f"Installer tersimpan di {installer_path}: {exc}")

    # --- Transport UI Refresh & Keys ---

    def _on_seek_release(self, _evt: wx.ScrollEvent) -> None:
        self._is_seeking = False
        dur = self.controller.engine.duration_seconds
        if dur > 0:
            target = (self.seek_slider.GetValue() / 1000.0) * dur
            self.controller.engine.seek_to(target)

    def _toggle_shuffle(self) -> None:
        active = self.controller.queue.toggle_shuffle()
        acc = self._t("tr_shuffle_on" if active else "tr_shuffle_off")
        bind_accessible_label(self.btn_shuffle, acc, acc)
        self.controller.announcer.announce(acc)

    def _cycle_repeat(self) -> None:
        mode = self.controller.queue.cycle_repeat_mode()
        symbols = {RepeatMode.OFF: "\U0001F501", RepeatMode.ALL: "\U0001F501", RepeatMode.ONE: "\U0001F502"}
        keys = {RepeatMode.OFF: "tr_repeat_off", RepeatMode.ALL: "tr_repeat_all", RepeatMode.ONE: "tr_repeat_one"}
        acc = self._t(keys[mode])
        self.btn_repeat.SetLabel(symbols[mode])
        bind_accessible_label(self.btn_repeat, acc, acc)
        self.controller.announcer.announce(acc)

    def _close_video_and_stop(self, announce: bool = True) -> None:
        if self._is_video_fullscreen:
            self._set_video_fullscreen(False, announce=False)
        self.controller.stop_playback()
        if self.video_container.IsShown():
            self.video_container.Hide()
            self._main_root.Layout()
        if self._search_results:
            self.home_list.SetFocus()
        else:
            self.btn_play_pause.SetFocus()
        if announce:
            self._show_status_message("Tampilan video ditutup dan pemutaran dihentikan.")
            self.controller.announcer.announce("Tampilan video ditutup dan pemutaran dihentikan")

    def _toggle_video_fullscreen(self) -> None:
        self._set_video_fullscreen(not self._is_video_fullscreen, announce=True)

    def _set_video_fullscreen(self, enabled: bool, announce: bool = True) -> None:
        if enabled == self._is_video_fullscreen:
            return
        self._is_video_fullscreen = enabled
        if enabled:
            self._search_was_shown = self.search_panel.IsShown()
            self.header_panel.Hide()
            self.search_panel.Hide()
            self.results_panel.Hide()
            self.home_list_card.Hide()
            self.transport_panel.Hide()
            self.btn_video_fullscreen.SetLabel("Perkecil Layar (Alt+F)")
            self.btn_close_video.Hide()
            self.btn_video_fullscreen.Hide()
            self.video_container.Show()
            self._video_sizer_item.SetProportion(1)
            self.ShowFullScreen(True, style=wx.FULLSCREEN_ALL)
            self._main_root.Layout()
            self.video_panel.SetFocus()
            if announce:
                self.controller.announcer.announce(
                    "Layar penuh video aktif. Tekan Alt+F untuk memperkecil, atau Escape untuk menutup video dan berhenti."
                )
        else:
            self.ShowFullScreen(False)
            self.header_panel.Show()
            if self._search_was_shown:
                self.search_panel.Show()
            self.results_panel.Show()
            self.home_list_card.Show()
            self.transport_panel.Show()
            self.btn_video_fullscreen.SetLabel("Layar Penuh (Alt+F)")
            self.btn_close_video.Show()
            self.btn_video_fullscreen.Show()
            self._video_sizer_item.SetProportion(0)
            is_video_active = (
                not getattr(self.controller, "_active_audio_only", True)
                and self.controller.queue.current_song is not None
            )
            if is_video_active:
                self.video_container.Show()
            else:
                self.video_container.Hide()
            self._main_root.Layout()
            if self._search_results:
                self.home_list.SetFocus()
            else:
                self.btn_play_pause.SetFocus()
            if announce:
                self.controller.announcer.announce("Layar penuh dimatikan, kembali ke ukuran normal.")

    def _on_volume_slider(self, pct: int) -> None:
        self.volume_val_lbl.SetLabel(f"{pct}%")
        self._schedule_dsp_commit(volume=pct)

    def _on_pitch_slider(self, steps: int) -> None:
        st = steps / 2.0
        self.pitch_val_lbl.SetLabel(f"{st:+.1f} st")
        self._schedule_dsp_commit(pitch=st)

    def _schedule_dsp_commit(self, volume: Optional[int] = None, pitch: Optional[float] = None) -> None:
        if self._dsp_slider_timer is not None:
            try:
                self._dsp_slider_timer.Stop()
            except Exception:
                pass
            self._dsp_slider_timer = None

        def _commit() -> None:
            self._dsp_slider_timer = None
            if not self:
                return
            if volume is not None:
                self.controller.set_volume_percent(volume)
            if pitch is not None:
                self.controller.set_pitch_semitones(pitch)

        self._dsp_slider_timer = wx.CallLater(80, _commit)

    def _refresh_dsp_ui(self) -> None:
        s = self.controller.config.settings
        if self.volume_slider.GetValue() != s.volume_percent:
            self.volume_slider.SetValue(s.volume_percent)
        v_txt = f"{s.volume_percent}%"
        if self.volume_val_lbl.GetLabel() != v_txt:
            self.volume_val_lbl.SetLabel(v_txt)
        p_val = int(round(s.pitch_semitones * 2))
        if self.pitch_slider.GetValue() != p_val:
            self.pitch_slider.SetValue(p_val)
        p_txt = f"{s.pitch_semitones:+.1f} st"
        if self.pitch_val_lbl.GetLabel() != p_txt:
            self.pitch_val_lbl.SetLabel(p_txt)

    def _refresh_transport_ui(self) -> None:
        song = self.controller.queue.current_song
        if song:
            self.now_playing_lbl.SetLabel(f"{song.title} - {song.artist}")
        else:
            self.now_playing_lbl.SetLabel(self._t("no_song"))
        playing = self.controller.engine.is_playing
        self.btn_play_pause.SetLabel("\u23F8" if playing else "\u25B6")
        pp_acc = self._t("tr_pause_acc" if playing else "tr_play_acc")
        pp_mini = self._t("tr_pause_mini" if playing else "tr_play_mini")
        bind_accessible_label(self.btn_play_pause, pp_acc, pp_acc)
        if 2 in self.transport_mini_labels:
            self.transport_mini_labels[2].SetLabel(pp_mini)

        shuf_active = self.controller.queue.is_shuffle
        shuf_acc = self._t("tr_shuffle_on" if shuf_active else "tr_shuffle_off")
        bind_accessible_label(self.btn_shuffle, shuf_acc, shuf_acc)

        rep_mode = self.controller.queue.repeat_mode
        rep_symbols = {RepeatMode.OFF: "\U0001F501", RepeatMode.ALL: "\U0001F501", RepeatMode.ONE: "\U0001F502"}
        rep_keys = {RepeatMode.OFF: "tr_repeat_off", RepeatMode.ALL: "tr_repeat_all", RepeatMode.ONE: "tr_repeat_one"}
        self.btn_repeat.SetLabel(rep_symbols[rep_mode])
        rep_acc = self._t(rep_keys[rep_mode])
        bind_accessible_label(self.btn_repeat, rep_acc, rep_acc)
        self._refresh_dsp_ui()

        is_video_mode = (
            not getattr(self.controller, "_active_audio_only", True)
            and song is not None
        )
        if is_video_mode:
            self.status_badge_lbl.SetLabel(self._t("badge_video"))
            if not self.video_container.IsShown():
                self.video_container.Show()
                self._main_root.Layout()
        else:
            badge_key = "badge_playing" if playing else ("badge_paused" if song else "badge_ready")
            self.status_badge_lbl.SetLabel(self._t(badge_key))
            if self._is_video_fullscreen:
                self._set_video_fullscreen(False, announce=False)
            elif self.video_container.IsShown():
                self.video_container.Hide()
                self._main_root.Layout()

    def _refresh_position_ui(self, pos_sec: float, dur_sec: float) -> None:
        total = dur_sec or (self.controller.queue.current_song.duration_seconds if self.controller.queue.current_song else 0)
        new_label = f"{format_duration(pos_sec)} / {format_duration(total)}"
        if self.time_lbl.GetLabel() != new_label:
            self.time_lbl.SetLabel(new_label)
        if not self._is_seeking and total > 0:
            val = max(0, min(1000, int((pos_sec / total) * 1000)))
            if self.seek_slider.GetValue() != val:
                self.seek_slider.SetValue(val)

    def _on_song_list_key(self, event: wx.KeyEvent, activate_cb) -> None:
        if event.GetKeyCode() in (wx.WXK_RETURN, wx.WXK_NUMPAD_ENTER):
            activate_cb()
        else:
            event.Skip()

    def _on_char_hook(self, event: wx.KeyEvent) -> None:
        code = event.GetKeyCode()
        focused = self.FindFocus()
        if event.AltDown() and code in (ord("F"), ord("f")):
            self._toggle_video_fullscreen()
            return
        if code == wx.WXK_ESCAPE and (self.video_container.IsShown() or self._is_video_fullscreen):
            self._close_video_and_stop(announce=True)
            return
        if code in (wx.WXK_RETURN, wx.WXK_NUMPAD_ENTER):
            if focused is self.home_list:
                self._play_selected_home(audio_only=not event.AltDown())
                return
            if event.AltDown() and self._search_results and focused is not self.search_input:
                self._play_selected_home(audio_only=False)
                return
        if code == wx.WXK_SPACE and not isinstance(focused, (wx.TextCtrl, wx.Button, wx.Slider, wx.CheckBox, wx.Choice)):
            self._toggle_play_or_start_selected()
            return
        if code == wx.WXK_MEDIA_PLAY_PAUSE:
            self._toggle_play_or_start_selected()
        elif code == wx.WXK_MEDIA_NEXT_TRACK:
            self.controller.play_next()
        elif code == wx.WXK_MEDIA_PREV_TRACK:
            self.controller.play_previous()
        elif code == wx.WXK_MEDIA_STOP:
            self.controller.stop_playback()
            self._refresh_transport_ui()
        else:
            event.Skip()

    def _show_status_message(self, msg: str) -> None:
        self.status_bar.SetStatusText(msg)

    def _on_close(self, event: wx.CloseEvent) -> None:
        if self._active_download_dlg:
            try:
                self._active_download_dlg.close_safely()
            except Exception:
                pass
            self._active_download_dlg = None
        if self._active_vocal_dlg:
            try:
                self._active_vocal_dlg.close_safely()
            except Exception:
                pass
            self._active_vocal_dlg = None
        self.controller.shutdown()
        event.Skip()
