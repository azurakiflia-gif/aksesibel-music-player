from __future__ import annotations

import wx


class AccessibleLabel(wx.Accessible):
    """Provides explicit MSAA/UIA accName & accDescription on Windows symbol buttons."""

    def __init__(self, win: wx.Window, name: str, description: str = "") -> None:
        super().__init__(win)
        self.name = name
        self.description = description

    def GetName(self, childId: int):
        if childId in (0, wx.ACC_SELF):
            return (wx.ACC_OK, self.name)
        return (wx.ACC_NOT_IMPLEMENTED, "")

    def GetDescription(self, childId: int):
        if childId in (0, wx.ACC_SELF) and self.description:
            return (wx.ACC_OK, self.description)
        return (wx.ACC_NOT_IMPLEMENTED, "")


def bind_accessible_label(ctrl: wx.Window, name: str, description: str = "") -> AccessibleLabel:
    """Sets wx widget name, optional tooltip, and MSAA AccessibleLabel so NVDA reads symbol buttons reliably."""
    ctrl.SetName(name)
    if description:
        ctrl.SetToolTip(description)
    acc = ctrl.GetAccessible()
    if isinstance(acc, AccessibleLabel):
        acc.name = name
        acc.description = description
        return acc
    adapter = AccessibleLabel(ctrl, name=name, description=description)
    ctrl.SetAccessible(adapter)
    return adapter
