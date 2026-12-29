from __future__ import annotations

import threading
from pathlib import Path
from typing import Optional

import wx

from windows.core.models import MvsepModelOption, SeparationJobResult, Song, StemResult, format_duration
from windows.player.playback_controller import PlaybackController
from windows.services.mvsep_service import CATEGORIES, MODELS, models_for_category
from windows.ui.theme import (
    CARD_ALT_BG,
    CARD_BG,
    CYAN_ACCENT,
    DARK_BG,
    ELEVATED_BG,
    PRIMARY_PURPLE,
    PRIMARY_PURPLE_HOVER,
    RoundedCardPanel,
    TEXT_PRIMARY,
    TEXT_SECONDARY,
    make_font,
    style_modern_button,
)

SURFACE_BG = CARD_BG


class VocalRemoverDialog(wx.Dialog):
    """Accessible AI Vocal & Stem Separator dialog (MVSEP 37 models, screen-reader first)."""

    def __init__(self, parent: wx.Window, controller: PlaybackController, song: Song) -> None:
        super().__init__(
            parent,
            title=f"Pemisah Vokal AI (MVSEP) - {song.title}",
            size=(720, 680),
            style=wx.DEFAULT_DIALOG_STYLE | wx.RESIZE_BORDER,
        )
        self.controller = controller
        self.song = song
        self.SetBackgroundColour(DARK_BG)
        self.SetMinSize((600, 560))

        self._current_models: list[MvsepModelOption] = []
        self._cancel_event = threading.Event()
        self._is_running = False
        self._result: Optional[SeparationJobResult] = None
        self._initializing = True
        self._last_sep_stage = ""
        self._last_sep_bucket = -1
        self._last_stem_bucket = -1
        self._active_preview_label = ""
        self._preview_started = False

        self._build_ui()
        self._bind_shortcuts()

        self._state_cb = lambda: wx.CallAfter(self._refresh_preview_state)
        self._pos_cb = lambda pos, dur: wx.CallAfter(self._refresh_preview_position, pos, dur)
        self.controller.add_state_listener(self._state_cb)
        self.controller.add_position_listener(self._pos_cb)

        self.Bind(wx.EVT_CHAR_HOOK, self._on_char_hook)
        self.Bind(wx.EVT_CLOSE, self._on_close)
        self.CentreOnParent()

        self._initializing = False
        self.choice_category.SetFocus()
        self.controller.announcer.announce(
            f"Pemisah Vokal AI untuk {self.song.title}. Pilih kategori dan model, lalu tekan Mulai Pemisahan."
        )

    def _build_ui(self) -> None:
        panel = wx.Panel(self, style=wx.TAB_TRAVERSAL)
        panel.SetBackgroundColour(DARK_BG)
        panel.SetFont(make_font(panel, 0))
        sizer = wx.BoxSizer(wx.VERTICAL)

        # Header card
        hdr_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12, accent_top=True)
        hdr_box = wx.BoxSizer(wx.VERTICAL)
        title_lbl = wx.StaticText(hdr_card, label="Pemisah Vokal AI (MVSEP)")
        title_lbl.SetForegroundColour(TEXT_PRIMARY)
        title_lbl.SetFont(make_font(title_lbl, 3, bold=True))
        song_lbl = wx.StaticText(hdr_card, label=f"Lagu: {self.song.title} — {self.song.artist}")
        song_lbl.SetForegroundColour(CYAN_ACCENT)
        song_lbl.SetFont(make_font(song_lbl, 0, bold=True))
        hdr_box.Add(title_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)
        hdr_box.Add(song_lbl, 0, wx.LEFT | wx.RIGHT | wx.BOTTOM | wx.TOP, 6)
        hdr_card.SetSizer(hdr_box)
        sizer.Add(hdr_card, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 14)

        # Configuration & Process Card
        cfg_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12)
        cfg_box = wx.BoxSizer(wx.VERTICAL)

        grid = wx.FlexGridSizer(cols=2, vgap=8, hgap=12)
        grid.AddGrowableCol(1, 1)

        cat_lbl = wx.StaticText(cfg_card, label="&Kategori AI:")
        cat_lbl.SetForegroundColour(TEXT_SECONDARY)
        self.choice_category = wx.Choice(cfg_card, choices=CATEGORIES)
        self.choice_category.SetName("Kategori model AI pemisah vokal (12 kategori)")
        self.choice_category.SetSelection(0)
        self.choice_category.Bind(wx.EVT_CHOICE, lambda _e: self._on_category_changed())

        model_lbl = wx.StaticText(cfg_card, label="&Model AI (37):")
        model_lbl.SetForegroundColour(TEXT_SECONDARY)
        self.choice_model = wx.Choice(cfg_card, choices=[])
        self.choice_model.SetName("Model AI MVSEP (37 pilihan)")
        self.choice_model.Bind(wx.EVT_CHOICE, lambda _e: self._on_model_changed())

        fmt_lbl = wx.StaticText(cfg_card, label="&Format Hasil:")
        fmt_lbl.SetForegroundColour(TEXT_SECONDARY)
        self.choice_format = wx.Choice(
            cfg_card,
            choices=["MP3 320 kbps (Cepat & Jernih)", "WAV Lossless (Tanpa Kompresi)"],
        )
        self.choice_format.SetName("Format file audio hasil pemisahan")
        self.choice_format.SetSelection(0)
        self.choice_format.Bind(wx.EVT_CHOICE, lambda _e: self._on_format_changed())

        grid.Add(cat_lbl, 0, wx.ALIGN_CENTER_VERTICAL)
        grid.Add(self.choice_category, 1, wx.EXPAND)
        grid.Add(model_lbl, 0, wx.ALIGN_CENTER_VERTICAL)
        grid.Add(self.choice_model, 1, wx.EXPAND)
        grid.Add(fmt_lbl, 0, wx.ALIGN_CENTER_VERTICAL)
        grid.Add(self.choice_format, 1, wx.EXPAND)
        cfg_box.Add(grid, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 14)

        desc_lbl = wx.StaticText(cfg_card, label="Keterangan Model (dapat difokus dengan Tab):")
        desc_lbl.SetForegroundColour(TEXT_SECONDARY)
        desc_lbl.SetFont(make_font(desc_lbl, -1))
        cfg_box.Add(desc_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 12)

        info_wrap = RoundedCardPanel(cfg_card, bg_colour=CARD_ALT_BG, radius=8)
        info_s = wx.BoxSizer(wx.VERTICAL)
        self.model_info_txt = wx.TextCtrl(
            info_wrap,
            value="",
            size=(-1, 42),
            style=wx.TE_READONLY | wx.TE_MULTILINE | wx.BORDER_NONE,
        )
        self.model_info_txt.SetName("Keterangan model AI terpilih")
        self.model_info_txt.SetBackgroundColour(CARD_ALT_BG)
        self.model_info_txt.SetForegroundColour(TEXT_PRIMARY)
        info_s.Add(self.model_info_txt, 1, wx.EXPAND | wx.ALL, 6)
        info_wrap.SetSizer(info_s)
        cfg_box.Add(info_wrap, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 10)

        # Action buttons
        btn_row = wx.BoxSizer(wx.HORIZONTAL)
        self.btn_start = wx.Button(cfg_card, label="&Mulai Pemisahan", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_start.SetName("Mulai proses pemisahan vokal AI (Alt+M)")
        style_modern_button(self.btn_start, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
        self.btn_start.SetFont(make_font(self.btn_start, 0, bold=True))
        self.btn_start.Bind(wx.EVT_BUTTON, lambda _e: self._start_separation())

        self.btn_cancel = wx.Button(cfg_card, label="&Batalkan Proses", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_cancel.SetName("Batalkan proses pemisahan vokal yang sedang berjalan (Alt+B)")
        style_modern_button(self.btn_cancel, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        self.btn_cancel.Disable()
        self.btn_cancel.Bind(wx.EVT_BUTTON, lambda _e: self._cancel_separation())

        self.btn_check_status = wx.Button(cfg_card, label="&Cek Status", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_check_status.SetName("Bacakan status pemisahan dan posisi pratinjau (Ctrl+I)")
        style_modern_button(self.btn_check_status, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_check_status.Bind(wx.EVT_BUTTON, lambda _e: self.announce_dialog_status())

        self.btn_hide_bg = wx.Button(
            cfg_card, label="&Sembunyikan di Latar Belakang", size=(-1, 34), style=wx.BORDER_NONE
        )
        self.btn_hide_bg.SetName("Sembunyikan jendela dan biarkan pemisahan berjalan di latar belakang (Alt+S)")
        style_modern_button(self.btn_hide_bg, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_hide_bg.Bind(wx.EVT_BUTTON, lambda _e: self._hide_to_background())

        btn_row.Add(self.btn_start, 0, wx.RIGHT, 8)
        btn_row.Add(self.btn_cancel, 0, wx.RIGHT, 8)
        btn_row.Add(self.btn_check_status, 0, wx.RIGHT, 8)
        btn_row.Add(self.btn_hide_bg, 0)
        cfg_box.Add(btn_row, 0, wx.LEFT | wx.RIGHT | wx.TOP, 12)

        # Separation progress (read-only TextCtrl for screen reader Tab inspection + Gauge)
        status_hdr = wx.StaticText(cfg_card, label="Status Pemisahan:")
        status_hdr.SetForegroundColour(TEXT_SECONDARY)
        status_hdr.SetFont(make_font(status_hdr, -1))
        cfg_box.Add(status_hdr, 0, wx.LEFT | wx.RIGHT | wx.TOP, 12)

        status_wrap = RoundedCardPanel(cfg_card, bg_colour=CARD_ALT_BG, radius=8)
        status_s = wx.BoxSizer(wx.VERTICAL)
        self.status_txt = wx.TextCtrl(
            status_wrap,
            value="Pilih model lalu tekan Mulai Pemisahan.",
            style=wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.status_txt.SetName("Status proses pemisahan vokal")
        self.status_txt.SetBackgroundColour(CARD_ALT_BG)
        self.status_txt.SetForegroundColour(TEXT_PRIMARY)
        status_s.Add(self.status_txt, 1, wx.EXPAND | wx.ALL, 6)
        status_wrap.SetSizer(status_s)

        self.progress_gauge = wx.Gauge(cfg_card, range=100, size=(-1, 10))
        self.progress_gauge.SetName("Indikator progres pemisahan vokal")
        cfg_box.Add(status_wrap, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 10)
        cfg_box.Add(self.progress_gauge, 0, wx.EXPAND | wx.ALL, 12)

        cfg_card.SetSizer(cfg_box)
        sizer.Add(cfg_card, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 14)

        # Results stems card (keep ListBox without wx.WANTS_CHARS so Tab / Shift+Tab always traverse cleanly)
        stems_card = RoundedCardPanel(panel, bg_colour=CARD_BG, radius=12)
        stems_box = wx.BoxSizer(wx.VERTICAL)

        stems_lbl = wx.StaticText(
            stems_card,
            label="Hasil &Stem (Panah Atas/Bawah untuk memilih, Enter untuk memutar, Ctrl+S untuk simpan):",
        )
        stems_lbl.SetForegroundColour(CYAN_ACCENT)
        stems_lbl.SetFont(make_font(stems_lbl, 0, bold=True))
        stems_box.Add(stems_lbl, 0, wx.LEFT | wx.RIGHT | wx.TOP, 14)

        list_wrap = RoundedCardPanel(stems_card, bg_colour=CARD_ALT_BG, radius=8)
        list_s = wx.BoxSizer(wx.VERTICAL)
        self.stems_list = wx.ListBox(list_wrap, size=(-1, 130), style=wx.LB_SINGLE | wx.BORDER_NONE)
        self.stems_list.SetName("Daftar hasil pemisahan audio (belum ada hasil)")
        self.stems_list.SetBackgroundColour(CARD_ALT_BG)
        self.stems_list.SetForegroundColour(TEXT_PRIMARY)
        self.stems_list.SetFont(make_font(self.stems_list, 1))
        self.stems_list.Bind(wx.EVT_LISTBOX_DCLICK, lambda _e: self._preview_selected_stem())
        list_s.Add(self.stems_list, 1, wx.EXPAND | wx.ALL, 6)
        list_wrap.SetSizer(list_s)
        stems_box.Add(list_wrap, 1, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)

        # Stem preview / download progress
        stem_info_row = wx.BoxSizer(wx.HORIZONTAL)
        stem_prog_wrap = RoundedCardPanel(stems_card, bg_colour=CARD_ALT_BG, radius=8)
        stem_prog_s = wx.BoxSizer(wx.VERTICAL)
        self.stem_progress_txt = wx.TextCtrl(
            stem_prog_wrap,
            value="Belum ada pratinjau stem yang diputar.",
            style=wx.TE_READONLY | wx.BORDER_NONE,
        )
        self.stem_progress_txt.SetName("Status unduh dan pratinjau stem")
        self.stem_progress_txt.SetBackgroundColour(CARD_ALT_BG)
        self.stem_progress_txt.SetForegroundColour(TEXT_SECONDARY)
        stem_prog_s.Add(self.stem_progress_txt, 1, wx.EXPAND | wx.ALL, 6)
        stem_prog_wrap.SetSizer(stem_prog_s)

        self.preview_time_lbl = wx.StaticText(stems_card, label="00:00 / 00:00")
        self.preview_time_lbl.SetForegroundColour(CYAN_ACCENT)
        self.preview_time_lbl.SetFont(make_font(self.preview_time_lbl, 0, bold=True))
        stem_info_row.Add(stem_prog_wrap, 1, wx.ALIGN_CENTER_VERTICAL | wx.RIGHT, 10)
        stem_info_row.Add(self.preview_time_lbl, 0, wx.ALIGN_CENTER_VERTICAL)
        self.stem_gauge = wx.Gauge(stems_card, range=100, size=(-1, 8))
        self.stem_gauge.SetName("Indikator unduh stem")
        self.stem_gauge.Hide()
        stems_box.Add(stem_info_row, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 12)
        stems_box.Add(self.stem_gauge, 0, wx.EXPAND | wx.LEFT | wx.RIGHT | wx.TOP, 8)

        stem_btns = wx.BoxSizer(wx.HORIZONTAL)
        self.btn_preview = wx.Button(stems_card, label="&Putar Stem di Sini", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_preview.SetName("Putar stem terpilih di dalam jendela ini (Enter)")
        style_modern_button(self.btn_preview, fg=TEXT_PRIMARY, bg=PRIMARY_PURPLE, hover_bg=PRIMARY_PURPLE_HOVER)
        self.btn_preview.SetFont(make_font(self.btn_preview, 0, bold=True))
        self.btn_preview.Disable()
        self.btn_preview.Bind(wx.EVT_BUTTON, lambda _e: self._preview_selected_stem())

        self.btn_pause_preview = wx.Button(stems_card, label="Putar / &Jeda", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_pause_preview.SetName("Putar atau jeda pratinjau stem (Ctrl+P)")
        style_modern_button(self.btn_pause_preview, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_pause_preview.Disable()
        self.btn_pause_preview.Bind(wx.EVT_BUTTON, lambda _e: self._toggle_preview_play_pause())

        self.btn_save_stem = wx.Button(stems_card, label="&Simpan Stem ke Musik", size=(-1, 34), style=wx.BORDER_NONE)
        self.btn_save_stem.SetName("Simpan stem terpilih ke folder musik (Ctrl+S)")
        style_modern_button(self.btn_save_stem, fg=TEXT_PRIMARY, bg=ELEVATED_BG)
        self.btn_save_stem.Disable()
        self.btn_save_stem.Bind(wx.EVT_BUTTON, lambda _e: self._save_selected_stem())

        btn_close = wx.Button(stems_card, id=wx.ID_CLOSE, label="&Tutup", size=(90, 34), style=wx.BORDER_NONE)
        btn_close.SetName("Tutup jendela pemisah vokal (Escape)")
        style_modern_button(btn_close, fg=TEXT_SECONDARY, bg=ELEVATED_BG)
        btn_close.Bind(wx.EVT_BUTTON, lambda _e: self.Close())

        stem_btns.Add(self.btn_preview, 0, wx.RIGHT, 8)
        stem_btns.Add(self.btn_pause_preview, 0, wx.RIGHT, 8)
        stem_btns.Add(self.btn_save_stem, 1, wx.RIGHT, 8)
        stem_btns.Add(btn_close, 0)
        stems_box.Add(stem_btns, 0, wx.EXPAND | wx.ALL, 12)

        stems_card.SetSizer(stems_box)
        sizer.Add(stems_card, 1, wx.EXPAND | wx.ALL, 14)

        panel.SetSizer(sizer)
        outer = wx.BoxSizer(wx.VERTICAL)
        outer.Add(panel, 1, wx.EXPAND)
        self.SetSizer(outer)
        self._panel = panel
        self._on_category_changed()

    def _bind_shortcuts(self) -> None:
        ids = [wx.NewIdRef() for _ in range(7)]
        entries = [
            (wx.ACCEL_CTRL, ord("S"), ids[0]),
            (wx.ACCEL_CTRL, ord("P"), ids[1]),
            (wx.ACCEL_CTRL, ord("I"), ids[2]),
            (wx.ACCEL_CTRL, ord("T"), ids[3]),
            (wx.ACCEL_ALT, wx.WXK_LEFT, ids[4]),
            (wx.ACCEL_ALT, wx.WXK_RIGHT, ids[5]),
            (wx.ACCEL_CTRL, wx.WXK_RETURN, ids[6]),
        ]
        self.Bind(wx.EVT_MENU, lambda _e: self._save_selected_stem(), id=ids[0])
        self.Bind(wx.EVT_MENU, lambda _e: self._toggle_preview_play_pause(), id=ids[1])
        self.Bind(wx.EVT_MENU, lambda _e: self.announce_dialog_status(), id=ids[2])
        self.Bind(wx.EVT_MENU, lambda _e: self.announce_dialog_status(), id=ids[3])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.seek_relative(-10), id=ids[4])
        self.Bind(wx.EVT_MENU, lambda _e: self.controller.seek_relative(10), id=ids[5])
        self.Bind(wx.EVT_MENU, lambda _e: self._start_separation(), id=ids[6])
        self.SetAcceleratorTable(wx.AcceleratorTable(entries))

    def _on_char_hook(self, event: wx.KeyEvent) -> None:
        code = event.GetKeyCode()
        focused = self.FindFocus()
        if code in (wx.WXK_RETURN, wx.WXK_NUMPAD_ENTER):
            if focused is self.stems_list:
                self._preview_selected_stem()
                return
        if code == wx.WXK_SPACE and not isinstance(focused, (wx.Button, wx.Choice, wx.TextCtrl)):
            self._toggle_preview_play_pause()
            return
        if code == wx.WXK_ESCAPE:
            self.Close()
            return
        event.Skip()

    def _on_category_changed(self) -> None:
        cat = self.choice_category.GetStringSelection() or CATEGORIES[0]
        self._current_models = models_for_category(cat)
        self.choice_model.Set([m.name for m in self._current_models])
        if self._current_models:
            self.choice_model.SetSelection(0)
        self._on_model_changed(announce_category=cat if not self._initializing else None)

    def _on_model_changed(self, announce_category: Optional[str] = None) -> None:
        idx = self.choice_model.GetSelection()
        if 0 <= idx < len(self._current_models):
            model = self._current_models[idx]
            self.model_info_txt.SetValue(f"{model.name} — {model.desc}")
            if not self._initializing:
                if announce_category:
                    self.controller.announcer.announce(
                        f"Kategori {announce_category}, {len(self._current_models)} model. Terpilih {model.name}. {model.desc}"
                    )
                else:
                    self.controller.announcer.announce(f"Model {model.name}. {model.desc}")

    def _on_format_changed(self) -> None:
        if not self._initializing:
            sel = self.choice_format.GetStringSelection()
            if sel:
                self.controller.announcer.announce(f"Format hasil: {sel}")

    def _selected_model(self) -> MvsepModelOption:
        idx = self.choice_model.GetSelection()
        if 0 <= idx < len(self._current_models):
            return self._current_models[idx]
        return MODELS[0]

    def _start_separation(self) -> None:
        if self._is_running:
            return
        self._is_running = True
        self._cancel_event.clear()
        self._last_sep_stage = ""
        self._last_sep_bucket = -1
        self._preview_started = False
        self.btn_start.Disable()
        self.btn_cancel.Enable()
        self.stems_list.Set([])
        self.stems_list.SetName("Daftar hasil pemisahan audio (sedang memproses)")
        self.btn_preview.Disable()
        self.btn_pause_preview.Disable()
        self.btn_save_stem.Disable()

        model = self._selected_model()
        fmt_code = "1" if self.choice_format.GetSelection() == 1 else "0"
        self.status_txt.SetValue(f"Memulai pemisahan vokal dengan {model.name}...")
        self.progress_gauge.SetValue(5)
        self.controller.announcer.announce(f"Memulai pemisahan vokal dengan model {model.name}")

        def worker() -> None:
            try:
                res = self.controller.mvsep.separate_song(
                    song=self.song,
                    model=model,
                    output_format_code=fmt_code,
                    on_progress=lambda step, pct: wx.CallAfter(self._on_sep_progress, step, pct),
                    cancel_event=self._cancel_event,
                )
                wx.CallAfter(self._on_sep_success, res)
            except Exception as exc:
                wx.CallAfter(self._on_sep_error, str(exc))

        threading.Thread(target=worker, daemon=True).start()

    def _cancel_separation(self) -> None:
        self._cancel_event.set()
        self.controller.mvsep.cancel_job()
        self.status_txt.SetValue("Membatalkan tugas pemisahan...")
        self.controller.announcer.announce("Membatalkan proses pemisahan vokal")

    def _on_sep_progress(self, step: str, pct: int) -> None:
        if not self:
            return
        clamped = max(0, min(100, int(pct)))
        self.status_txt.SetValue(f"{step} ({clamped}%)")
        self.progress_gauge.SetValue(clamped)

        stage_key = step.split("(", 1)[0].strip()
        bucket = clamped // 25
        if stage_key != self._last_sep_stage or bucket > self._last_sep_bucket:
            self._last_sep_stage = stage_key
            self._last_sep_bucket = bucket
            self.controller.announcer.announce(f"{step}, {clamped} persen")

    def _on_sep_success(self, res: SeparationJobResult) -> None:
        if not self:
            return
        self._is_running = False
        self._result = res
        self.btn_start.Enable()
        self.btn_cancel.Disable()
        self.progress_gauge.SetValue(100)
        self.status_txt.SetValue(f"Selesai! {len(res.stems)} trek stem siap diputar atau disimpan.")

        display = []
        for stem in res.stems:
            mb = f" ({stem.size_bytes / (1024 * 1024):.1f} MB)" if stem.size_bytes > 0 else ""
            display.append(f"{stem.label}{mb}")
        self.stems_list.Set(display)
        if res.stems:
            self.stems_list.SetName(
                "Daftar hasil audio stem. Gunakan panah atas atau bawah untuk memilih, tekan Enter untuk memutar di jendela ini, atau Ctrl+S untuk menyimpan."
            )
            self.stems_list.SetSelection(0)
            self.btn_preview.Enable()
            self.btn_pause_preview.Enable()
            self.btn_save_stem.Enable()
            self.stems_list.SetFocus()
            first_label = res.stems[0].label
            self.controller.announcer.announce(
                f"Pemisahan vokal selesai, tersedia {len(res.stems)} hasil audio. Item pertama {first_label}. Tekan Enter untuk memutar atau Ctrl+S untuk menyimpan."
            )
        else:
            self.controller.announcer.announce("Pemisahan vokal selesai, tidak ada hasil stem.")

    def _on_sep_error(self, message: str) -> None:
        if not self:
            return
        self._is_running = False
        self.btn_start.Enable()
        self.btn_cancel.Disable()
        self.status_txt.SetValue(f"Gagal: {message}")
        self.btn_start.SetFocus()
        self.controller.announcer.announce(f"Pemisahan gagal: {message}")

    def _selected_stem(self) -> Optional[StemResult]:
        if not self._result:
            return None
        idx = self.stems_list.GetSelection()
        if 0 <= idx < len(self._result.stems):
            return self._result.stems[idx]
        return None

    def _preview_selected_stem(self) -> None:
        stem = self._selected_stem()
        if not stem or not self._result:
            self.controller.announcer.announce("Pilih hasil stem terlebih dahulu.")
            return
        self._download_stem_async(stem, save_permanently=False)

    def _toggle_preview_play_pause(self) -> None:
        if not self._preview_started and self._result and self._result.stems:
            self._preview_selected_stem()
            return
        self.controller.toggle_play_pause()
        self._refresh_preview_state()

    def _save_selected_stem(self) -> None:
        stem = self._selected_stem()
        if not stem or not self._result:
            self.controller.announcer.announce("Pilih hasil stem yang ingin disimpan terlebih dahulu.")
            return
        self._download_stem_async(stem, save_permanently=True)

    def _download_stem_async(self, stem: StemResult, save_permanently: bool) -> None:
        assert self._result is not None
        job_id = self._result.job_id
        action = "Menyimpan" if save_permanently else "Menyiapkan pratinjau"
        self._last_stem_bucket = -1
        self.stem_gauge.Show()
        self.stem_gauge.SetValue(0)
        self.stem_progress_txt.SetValue(f"{action} {stem.label}...")
        self.Layout()
        self.controller.announcer.announce(f"{action} {stem.label}")

        def on_prog(pct: int, dl: int, total: int) -> None:
            mb_dl = dl / (1024 * 1024)
            if total > 0:
                mb_tot = total / (1024 * 1024)
                txt = f"{action} {stem.label}: {pct}% ({mb_dl:.1f} / {mb_tot:.1f} MB)"
            else:
                txt = f"{action} {stem.label}: {mb_dl:.1f} MB..."
            wx.CallAfter(self._update_stem_progress, pct, txt)

        def worker() -> None:
            try:
                path = self.controller.mvsep.download_stem(
                    job_id=job_id,
                    stem=stem,
                    save_permanently=save_permanently,
                    on_progress=on_prog,
                )
                wx.CallAfter(self._on_stem_ready, stem, path, save_permanently)
            except Exception as exc:
                wx.CallAfter(self._on_stem_error, str(exc))

        threading.Thread(target=worker, daemon=True).start()

    def _update_stem_progress(self, pct: int, text: str) -> None:
        if not self:
            return
        self.stem_progress_txt.SetValue(text)
        if pct >= 0:
            clamped = max(0, min(100, pct))
            self.stem_gauge.SetValue(clamped)
            bucket = clamped // 25
            if bucket > self._last_stem_bucket and bucket in (1, 2, 3):
                self._last_stem_bucket = bucket
                self.controller.announcer.announce(f"Unduhan stem {clamped} persen")

    def _on_stem_ready(self, stem: StemResult, path: Path, saved: bool) -> None:
        if not self:
            return
        self.stem_gauge.SetValue(100)
        if saved:
            stem_song = Song(
                id=f"stem_{stem.id}_{path.stem}",
                title=f"{self.song.title} ({stem.label})",
                artist=self.song.artist,
                duration=self.song.duration,
                duration_seconds=self.song.duration_seconds,
                local_file_path=str(path),
                is_downloaded=True,
            )
            self.controller.storage.record_download(
                song=stem_song,
                local_file_path=str(path),
                format_label=f"Stem {stem.label}",
                file_size_bytes=path.stat().st_size,
            )
            self.stem_progress_txt.SetValue(f"Tersimpan di: {path}")
            self.controller.announcer.announce(f"{stem.label} tersimpan ke folder musik")
        else:
            self._active_preview_label = stem.label
            self._preview_started = True
            self.stem_progress_txt.SetValue(f"Pratinjau di jendela ini: {stem.label}")
            self.controller.preview_local_stem(str(path), f"{self.song.title} ({stem.label})")
            self._refresh_preview_state()

    def _on_stem_error(self, message: str) -> None:
        if not self:
            return
        self.stem_progress_txt.SetValue(f"Gagal mengunduh stem: {message}")
        self.controller.announcer.announce(f"Gagal mengunduh stem: {message}")

    def _refresh_preview_state(self) -> None:
        if not self:
            return
        if self._preview_started:
            playing = self.controller.engine.is_playing
            self.btn_pause_preview.SetLabel("Putar / &Jeda (Jeda)" if playing else "Putar / &Jeda (Putar)")
            if self._active_preview_label:
                state = "Sedang diputar" if playing else "Dijeda"
                self.stem_progress_txt.SetValue(f"{state}: {self._active_preview_label}")

    def _refresh_preview_position(self, pos: float, dur: float) -> None:
        if not self or not self._preview_started:
            return
        self.preview_time_lbl.SetLabel(f"{format_duration(pos)} / {format_duration(dur)}")

    def announce_dialog_status(self) -> str:
        parts = [self.status_txt.GetValue()]
        if self._preview_started and self._active_preview_label:
            pos = self.controller.engine.position_seconds
            dur = self.controller.engine.duration_seconds
            state = "Sedang diputar" if self.controller.engine.is_playing else "Dijeda"
            parts.append(
                f"Pratinjau {self._active_preview_label}, {state}, posisi {format_duration(pos)} dari {format_duration(dur)}"
            )
        msg = ". ".join(p for p in parts if p)
        self.controller.announcer.announce(msg)
        return msg

    def close_safely(self) -> None:
        self.controller.remove_state_listener(self._state_cb)
        self.controller.remove_position_listener(self._pos_cb)
        if self._is_running:
            self._cancel_event.set()
            self.controller.mvsep.cancel_job()
        try:
            self.Destroy()
        except Exception:
            pass

    def _hide_to_background(self) -> None:
        self.Hide()
        if self._is_running:
            self.controller.announcer.announce(
                "Jendela pemisah vokal disembunyikan. Proses pemisahan tetap berjalan di latar belakang."
            )
            parent = self.GetParent()
            if parent and hasattr(parent, "_show_status_message"):
                parent._show_status_message("Pemisahan vokal tetap berjalan di latar belakang...")
        else:
            self.controller.announcer.announce("Jendela pemisah vokal disembunyikan.")

    def _on_close(self, event: wx.CloseEvent) -> None:
        if self._is_running:
            event.Veto()
            self._hide_to_background()
            return
        self.controller.remove_state_listener(self._state_cb)
        self.controller.remove_position_listener(self._pos_cb)
        self.Destroy()
