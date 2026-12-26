from __future__ import annotations

import wx

# Modern Midnight Studio Palette
DARK_BG = wx.Colour(13, 15, 23)        # #0D0F17
CARD_BG = wx.Colour(22, 25, 37)        # #161925
CARD_ALT_BG = wx.Colour(28, 32, 48)    # #1C2030
ELEVATED_BG = wx.Colour(35, 40, 58)    # #23283A
HOVER_BG = wx.Colour(46, 53, 78)       # #2E354E
BORDER_SUBTLE = wx.Colour(46, 53, 78)  # #2E354E

PRIMARY_PURPLE = wx.Colour(124, 92, 255)      # #7C5CFF
PRIMARY_PURPLE_HOVER = wx.Colour(146, 119, 255)
CYAN_ACCENT = wx.Colour(34, 211, 238)         # #22D3EE
TEXT_PRIMARY = wx.Colour(245, 247, 255)       # #F5F7FF
TEXT_SECONDARY = wx.Colour(158, 167, 194)     # #9EA7C2
TEXT_MUTED = wx.Colour(114, 123, 150)         # #727B96


def make_font(
    base_win: wx.Window,
    delta: int = 0,
    bold: bool = False,
    family_name: str = "Segoe UI",
) -> wx.Font:
    font = base_win.GetFont()
    font.SetFaceName(family_name)
    if delta != 0:
        font.PointSize = max(7, font.PointSize + delta)
    if bold:
        font.MakeBold()
    return font


def style_modern_button(
    btn: wx.Button,
    fg: wx.Colour = TEXT_PRIMARY,
    bg: wx.Colour = ELEVATED_BG,
    hover_bg: wx.Colour | None = None,
) -> wx.Button:
    """Applies flat borderless styling with smooth hover feedback to a native wx.Button."""
    normal_bg = bg
    hover_col = hover_bg or (PRIMARY_PURPLE_HOVER if bg == PRIMARY_PURPLE else HOVER_BG)
    btn.SetForegroundColour(fg)
    btn.SetBackgroundColour(normal_bg)

    def _on_enter(_evt):
        if btn.IsEnabled():
            btn.SetBackgroundColour(hover_col)
            btn.Refresh()
        _evt.Skip()

    def _on_leave(_evt):
        btn.SetBackgroundColour(normal_bg)
        btn.Refresh()
        _evt.Skip()

    btn.Bind(wx.EVT_ENTER_WINDOW, _on_enter)
    btn.Bind(wx.EVT_LEAVE_WINDOW, _on_leave)
    return btn


class RoundedCardPanel(wx.Panel):
    """Elevated modern card container with smooth rounded corners and subtle 1px border."""

    def __init__(
        self,
        parent: wx.Window,
        bg_colour: wx.Colour = CARD_BG,
        border_colour: wx.Colour = BORDER_SUBTLE,
        radius: int = 12,
        accent_top: bool = False,
        style: int = wx.TAB_TRAVERSAL | wx.BORDER_NONE,
    ) -> None:
        super().__init__(parent, style=style)
        self._card_bg = bg_colour
        self._border_colour = border_colour
        self._radius = radius
        self._accent_top = accent_top
        self.SetBackgroundStyle(wx.BG_STYLE_PAINT)
        self.SetBackgroundColour(bg_colour)
        self.Bind(wx.EVT_PAINT, self._on_paint)
        self.Bind(wx.EVT_SIZE, lambda e: (self.Refresh(), e.Skip()))

    def _on_paint(self, _event: wx.PaintEvent) -> None:
        dc = wx.AutoBufferedPaintDC(self)
        parent = self.GetParent()
        outer_bg = parent.GetBackgroundColour() if parent else DARK_BG
        dc.SetBackground(wx.Brush(outer_bg))
        dc.Clear()

        w, h = self.GetClientSize()
        if w <= 2 or h <= 2:
            return
        gc = wx.GraphicsContext.Create(dc)
        if gc is None:
            return

        r = float(min(self._radius, w // 4, h // 4))
        path = gc.CreatePath()
        path.AddRoundedRectangle(0.5, 0.5, w - 1.0, h - 1.0, r)
        gc.SetBrush(gc.CreateBrush(wx.Brush(self._card_bg)))
        gc.SetPen(gc.CreatePen(wx.Pen(self._border_colour, 1)))
        gc.DrawPath(path)

        if self._accent_top and w > 24:
            accent_brush = gc.CreateLinearGradientBrush(
                12,
                1,
                w - 12,
                1,
                PRIMARY_PURPLE,
                CYAN_ACCENT,
            )
            gc.SetBrush(accent_brush)
            gc.SetPen(wx.TRANSPARENT_PEN)
            gc.DrawRoundedRectangle(14, 1, w - 28, 3, 1.5)


class HairlineDivider(wx.Panel):
    """Thin 1px horizontal divider for separating card sections cleanly."""

    def __init__(self, parent: wx.Window, colour: wx.Colour = BORDER_SUBTLE) -> None:
        super().__init__(parent, size=(-1, 1), style=wx.BORDER_NONE)
        self.SetBackgroundColour(colour)
