from __future__ import annotations

import wx

from windows.core.config import default_music_download_dir
from windows.core.i18n import tr
from windows.core.models import AUDIO_QUALITY_OPTIONS, DOWNLOAD_OPTIONS
from windows.player.playback_controller import PlaybackController
from windows.ui.theme import (
    CARD_ALT_BG,
    CARD_BG,
    CYAN_ACCENT,
    DARK_BG,
    ELEVATED_BG,
    PRIMARY_PURPLE,
    RoundedCardPanel,
    TEXT_PRIMARY,
    TEXT_SECONDARY,
    make_font,
    style_modern_button,
)


class SettingsDialog(wx.Dialog):
    """Modern, accessible Settings dialog opened from the Menu Bar or Ctrl+O."""

    def __init__(
        self,
        parent: wx.Window,
        controller: PlaybackController,
        **_unused,
    ) -> None:
        lang = controller.config.settings.language
        super().__init__(
            parent,
            title=tr(lang, "dlg_settings_title"),
            size=(660, 565),
            style=wx.DEFAULT_DIALOG_STYLE | wx.RESIZE_BORDER,
        )
        self.controller = controller
        self.SetBackgroundColour(DARK_BG)
        self.SetMinSize((560, 480))

        self._build_ui()
        self.refresh_storage_and_cache()
        self.Bind(wx.EVT_CHAR_HOOK, self._on_char_hook)
        self.CentreOnParent()

    def _build_ui(self) -> None:
        outer = wx.BoxSizer(wx.VERTICAL)
        panel = wx.ScrolledWindow(self, style=wx.TAB_TRAVERSAL | wx.VSCROLL)
        panel.SetScrollRate(0, 16)
        panel.SetBackgroundColour(DARK_BG)
        sizer = wx.BoxSizer(wx.VERTICAL)
        s = self.controller.config.settings
        lang = s.language

        # --- Card 1: Jalur Unduhan & Cache ---
        storage_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12, accent_top=True)
        storage_sizer = wx.BoxSizer(wx.VERTICAL)

        dl_row = wx.BoxSizer(wx.HORIZONTAL)
        dl_input_box = RoundedCardPanel(storage_card, bg_colour=CARD_ALT_BG, radius=8)
        dl_in_s = wx.BoxSizer(wx.HORIZONTAL)
        self.download_folder_txt = wx.TextCtrl(
            dl_input_box,
            value=s.download_folder,
            style=wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.download_folder_txt.SetFont(make_font(self.download_folder_txt))
        self.download_folder_txt.SetName("Jalur unduhan")
        self.download_folder_txt.SetBackgroundColour(CARD_ALT_BG)
        self.download_folder_txt.SetForegroundColour(TEXT_PRIMARY)
        dl_in_s.Add(self.download_folder_txt, 1, wx.EXPAND | wx.ALL, 8)
        dl_input_box.SetSizer(dl_in_s)

        self.btn_choose_download_dir = wx.Button(
            storage_card, label=tr(lang, "btn_choose_dl"), style=wx.BORDER_NONE
        )
        self.btn_choose_download_dir.SetFont(make_font(self.btn_choose_download_dir, bold=True))
        self.btn_choose_download_dir.SetName(tr(lang, "btn_choose_dl").replace("&", ""))
        style_modern_button(self.btn_choose_download_dir, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE)
        self.btn_choose_download_dir.SetMinSize((-1, 34))
        self.btn_choose_download_dir.Bind(wx.EVT_BUTTON, lambda _e: self._choose_download_folder())

        self.btn_reset_download_dir = wx.Button(
            storage_card, label=tr(lang, "btn_reset_dl"), style=wx.BORDER_NONE
        )
        self.btn_reset_download_dir.SetFont(make_font(self.btn_reset_download_dir))
        self.btn_reset_download_dir.SetName(tr(lang, "btn_reset_dl").replace("&", ""))
        style_modern_button(self.btn_reset_download_dir, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        self.btn_reset_download_dir.SetMinSize((-1, 34))
        self.btn_reset_download_dir.Bind(wx.EVT_BUTTON, lambda _e: self._reset_download_folder())

        dl_row.Add(dl_input_box, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        dl_row.Add(self.btn_choose_download_dir, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 6)
        dl_row.Add(self.btn_reset_download_dir, 0, wx.ALIGN_CENTER_VERTICAL)
        storage_sizer.Add(dl_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 14)

        fmt_row = wx.BoxSizer(wx.HORIZONTAL)
        fmt_lbl = wx.StaticText(storage_card, label=tr(lang, "lbl_dl_format"))
        fmt_lbl.SetFont(make_font(fmt_lbl, bold=True))
        fmt_lbl.SetForegroundColour(TEXT_SECONDARY)
        self.choice_download_format = wx.Choice(
            storage_card,
            choices=[opt.label for opt in DOWNLOAD_OPTIONS],
        )
        self.choice_download_format.SetName("Format file unduhan default")
        cur_idx = next(
            (i for i, opt in enumerate(DOWNLOAD_OPTIONS) if opt.code == s.download_format),
            1,
        )
        self.choice_download_format.SetSelection(cur_idx)
        self.choice_download_format.Bind(wx.EVT_CHOICE, lambda _e: self._on_download_format_changed())
        fmt_row.Add(fmt_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        fmt_row.Add(self.choice_download_format, 1, wx.ALIGN_CENTER_VERTICAL)
        storage_sizer.Add(fmt_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)

        cache_row = wx.BoxSizer(wx.HORIZONTAL)
        cache_box = RoundedCardPanel(storage_card, bg_colour=CARD_ALT_BG, radius=8)
        c_in_s = wx.BoxSizer(wx.HORIZONTAL)
        self.cache_status_txt = wx.TextCtrl(
            cache_box,
            value="Cache: 0 file (0.0 MB)",
            style=wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.cache_status_txt.SetFont(make_font(self.cache_status_txt))
        self.cache_status_txt.SetName("Cache")
        self.cache_status_txt.SetBackgroundColour(CARD_ALT_BG)
        self.cache_status_txt.SetForegroundColour(TEXT_PRIMARY)
        c_in_s.Add(self.cache_status_txt, 1, wx.EXPAND | wx.ALL, 8)
        cache_box.SetSizer(c_in_s)

        self.btn_clear_cache = wx.Button(
            storage_card, label=tr(lang, "btn_clear_cache"), style=wx.BORDER_NONE
        )
        self.btn_clear_cache.SetFont(make_font(self.btn_clear_cache, bold=True))
        self.btn_clear_cache.SetName(tr(lang, "btn_clear_cache").replace("&", ""))
        style_modern_button(self.btn_clear_cache, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_clear_cache.SetMinSize((-1, 34))
        self.btn_clear_cache.Bind(wx.EVT_BUTTON, lambda _e: self._clear_cache())

        cache_row.Add(cache_box, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 8)
        cache_row.Add(self.btn_clear_cache, 0, wx.ALIGN_CENTER_VERTICAL)
        storage_sizer.Add(cache_row, 0, wx.EXPAND | wx.ALL, 14)
        storage_card.SetSizer(storage_sizer)
        sizer.Add(storage_card, 0, wx.EXPAND | wx.ALL, 12)

        # --- Card 2: Pemutaran & Aksesibilitas ---
        pref_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12)
        pref_sizer = wx.BoxSizer(wx.VERTICAL)

        pref_hdr = wx.StaticText(pref_card, label=tr(lang, "pref_box"))
        pref_hdr.SetFont(make_font(pref_hdr, delta=1, bold=True))
        pref_hdr.SetForegroundColour(CYAN_ACCENT)
        pref_sizer.Add(pref_hdr, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)

        qual_row = wx.BoxSizer(wx.HORIZONTAL)
        qual_lbl = wx.StaticText(pref_card, label=tr(lang, "lbl_audio_quality"))
        qual_lbl.SetFont(make_font(qual_lbl, bold=True))
        qual_lbl.SetForegroundColour(TEXT_SECONDARY)
        self.choice_audio_quality = wx.Choice(
            pref_card,
            choices=[tr(lang, f"audio_q_{opt.code}") for opt in AUDIO_QUALITY_OPTIONS],
        )
        self.choice_audio_quality.SetName(tr(lang, "lbl_audio_quality").replace("&", "").rstrip(":"))
        qual_idx = next(
            (i for i, opt in enumerate(AUDIO_QUALITY_OPTIONS) if opt.code == s.audio_quality),
            0,
        )
        self.choice_audio_quality.SetSelection(qual_idx)
        self.choice_audio_quality.Bind(wx.EVT_CHOICE, lambda _e: self._on_audio_quality_changed())
        qual_row.Add(qual_lbl, 0, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        qual_row.Add(self.choice_audio_quality, 1, wx.ALIGN_CENTER_VERTICAL)
        pref_sizer.Add(qual_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)

        self.chk_audio_only = wx.CheckBox(pref_card, label=tr(lang, "chk_audio_only"))
        self.chk_audio_only.SetFont(make_font(self.chk_audio_only))
        self.chk_audio_only.SetValue(s.audio_only_mode)
        self.chk_audio_only.SetForegroundColour(TEXT_PRIMARY)
        self.chk_audio_only.SetBackgroundColour(CARD_BG)
        self.chk_audio_only.Bind(
            wx.EVT_CHECKBOX,
            lambda _e: self.controller.set_audio_only_mode(self.chk_audio_only.GetValue()),
        )

        self.chk_auto_next = wx.CheckBox(pref_card, label=tr(lang, "chk_auto_next"))
        self.chk_auto_next.SetFont(make_font(self.chk_auto_next))
        self.chk_auto_next.SetValue(s.auto_next_enabled)
        self.chk_auto_next.SetForegroundColour(TEXT_PRIMARY)
        self.chk_auto_next.SetBackgroundColour(CARD_BG)
        self.chk_auto_next.Bind(wx.EVT_CHECKBOX, lambda _e: self._toggle_auto_next())

        self.chk_announce = wx.CheckBox(pref_card, label=tr(lang, "chk_announce"))
        self.chk_announce.SetFont(make_font(self.chk_announce))
        self.chk_announce.SetValue(s.announce_actions)
        self.chk_announce.SetForegroundColour(TEXT_PRIMARY)
        self.chk_announce.SetBackgroundColour(CARD_BG)
        self.chk_announce.Bind(
            wx.EVT_CHECKBOX,
            lambda _e: self.controller.set_announce_actions(self.chk_announce.GetValue()),
        )

        pref_sizer.Add(self.chk_audio_only, 0, wx.LEFT | wx.RIGHT | wx.TOP, 10)
        pref_sizer.Add(self.chk_auto_next, 0, wx.LEFT | wx.RIGHT | wx.TOP, 8)
        pref_sizer.Add(self.chk_announce, 0, wx.LEFT | wx.RIGHT | wx.TOP | wx.BOTTOM, 10)
        pref_card.SetSizer(pref_sizer)
        sizer.Add(pref_card, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 12)

        # --- Card 3: Open With & Pemutar Bawaan Windows ---
        assoc_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12)
        assoc_sizer = wx.BoxSizer(wx.VERTICAL)
        assoc_hdr = wx.StaticText(assoc_card, label=tr(lang, "assoc_box"))
        assoc_hdr.SetFont(make_font(assoc_hdr, delta=1, bold=True))
        assoc_hdr.SetForegroundColour(CYAN_ACCENT)
        assoc_sizer.Add(assoc_hdr, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)

        assoc_row = wx.BoxSizer(wx.HORIZONTAL)
        self.btn_register_open_with = wx.Button(
            assoc_card, label=tr(lang, "btn_register_open_with"), style=wx.BORDER_NONE
        )
        self.btn_register_open_with.SetFont(make_font(self.btn_register_open_with, bold=True))
        self.btn_register_open_with.SetName(tr(lang, "btn_register_open_with").replace("&", ""))
        style_modern_button(self.btn_register_open_with, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE)
        self.btn_register_open_with.SetMinSize((-1, 34))
        self.btn_register_open_with.Bind(wx.EVT_BUTTON, lambda _e: self._register_open_with())

        self.btn_default_apps = wx.Button(
            assoc_card, label=tr(lang, "btn_default_apps"), style=wx.BORDER_NONE
        )
        self.btn_default_apps.SetFont(make_font(self.btn_default_apps))
        self.btn_default_apps.SetName(tr(lang, "btn_default_apps").replace("&", ""))
        style_modern_button(self.btn_default_apps, fg=CYAN_ACCENT, bg=ELEVATED_BG)
        self.btn_default_apps.SetMinSize((-1, 34))
        self.btn_default_apps.Bind(wx.EVT_BUTTON, lambda _e: self._open_default_apps())

        assoc_row.Add(self.btn_register_open_with, 0, wx.RIGHT, 8)
        assoc_row.Add(self.btn_default_apps, 0)
        assoc_sizer.Add(assoc_row, 0, wx.ALL, 14)
        assoc_card.SetSizer(assoc_sizer)
        sizer.Add(assoc_card, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.BOTTOM, 12)

        panel.SetSizer(sizer)
        outer.Add(panel, 1, wx.EXPAND)

        btn_close = wx.Button(self, id=wx.ID_CLOSE, label=tr(lang, "btn_close"), style=wx.BORDER_NONE)
        btn_close.SetFont(make_font(btn_close, bold=True))
        btn_close.SetName(tr(lang, "btn_close").replace("&", ""))
        style_modern_button(btn_close, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        btn_close.SetMinSize((100, 34))
        btn_close.Bind(wx.EVT_BUTTON, lambda _e: self.Close())
        outer.Add(btn_close, 0, wx.ALIGN_RIGHT | wx.LEFT | wx.RIGHT | wx.BOTTOM, 12)

        self.SetSizer(outer)

    def _on_char_hook(self, event: wx.KeyEvent) -> None:
        if event.GetKeyCode() == wx.WXK_ESCAPE:
            self.Close()
            return
        event.Skip()

    def refresh_storage_and_cache(self) -> None:
        self.download_folder_txt.SetValue(self.controller.config.settings.download_folder)
        count, total_bytes = self.controller.get_cache_stats()
        mb = total_bytes / (1024 * 1024)
        self.cache_status_txt.SetValue(f"Cache: {count} file ({mb:.1f} MB)")

    def _choose_download_folder(self) -> None:
        cur = self.controller.config.settings.download_folder
        dlg = wx.DirDialog(
            self,
            "Pilih jalur unduhan",
            defaultPath=cur,
            style=wx.DD_DEFAULT_STYLE | wx.DD_DIR_MUST_EXIST,
        )
        try:
            if dlg.ShowModal() == wx.ID_OK:
                chosen = self.controller.set_download_folder(dlg.GetPath())
                self.download_folder_txt.SetValue(chosen)
        finally:
            dlg.Destroy()

    def _reset_download_folder(self) -> None:
        default_dir = str(default_music_download_dir())
        chosen = self.controller.set_download_folder(default_dir)
        self.download_folder_txt.SetValue(chosen)

    def _clear_cache(self) -> None:
        self.controller.clear_cache()
        self.refresh_storage_and_cache()

    def _toggle_auto_next(self) -> None:
        self.controller.config.settings.auto_next_enabled = self.chk_auto_next.GetValue()
        self.controller.config.save()

    def _on_download_format_changed(self) -> None:
        idx = self.choice_download_format.GetSelection()
        if 0 <= idx < len(DOWNLOAD_OPTIONS):
            self.controller.set_download_format(DOWNLOAD_OPTIONS[idx].code)

    def _on_audio_quality_changed(self) -> None:
        idx = self.choice_audio_quality.GetSelection()
        if 0 <= idx < len(AUDIO_QUALITY_OPTIONS):
            self.controller.set_audio_quality(AUDIO_QUALITY_OPTIONS[idx].code)

    def _register_open_with(self) -> None:
        from windows.services.file_association import register_windows_file_associations

        ok, detail = register_windows_file_associations()
        if ok:
            self.controller.announcer.announce(
                "Aksesibel Music Player terdaftar di Open With dan Pemutar Bawaan Windows."
            )
            wx.MessageBox(
                "Berhasil didaftarkan!\n\n"
                "Sekarang Anda dapat klik kanan file musik/video -> Open with -> Aksesibel Music Player, "
                "atau menjadikannya pemutar bawaan di Pengaturan Default Apps Windows.",
                "Registrasi Berhasil",
                wx.OK | wx.ICON_INFORMATION,
                parent=self,
            )
        else:
            self.controller.announcer.announce(f"Gagal mendaftar Open With: {detail}")
            wx.MessageBox(f"Gagal mendaftar: {detail}", "Error", wx.OK | wx.ICON_ERROR, parent=self)

    def _open_default_apps(self) -> None:
        from windows.services.file_association import (
            open_windows_default_apps_settings,
            register_windows_file_associations,
        )

        register_windows_file_associations()
        opened = open_windows_default_apps_settings()
        if opened:
            self.controller.announcer.announce(
                "Membuka Pengaturan Aplikasi Bawaan Windows. Cari Aksesibel Music Player untuk menjadikannya pemutar default."
            )
