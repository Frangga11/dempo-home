"""Regression contracts for popup-only translucent glass and protected UI behavior."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "launcher/app/src/main/java/com/gathin/tvhome"


class PopupFamilyGlassMaterialContractTest(unittest.TestCase):
    def test_settings_shell_changes_material_only_and_keeps_white_text(self):
        settings = (JAVA / "ModernSettingsDialog.java").read_text(encoding="utf-8")
        tokens = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
        rows = (JAVA / "SettingsRows.java").read_text(encoding="utf-8")
        sheet = (JAVA / "SettingsSheet.java").read_text(encoding="utf-8")
        self.assertIn("UniversalGlassMaterial.panel(ctx, owner, density, TvUiTokens.POPUP_RADIUS_DP", rows)
        self.assertIn("UniversalGlassMaterial.controlIdle(ctx, density, radiusDp", rows)
        # One glass each, and never the dialog style's second one behind it.
        self.assertIn("root.setBackground(SettingsRows.panel(activity, root, density))", settings)
        self.assertIn("root.setBackground(SettingsRows.panel(context, root, density))", sheet)
        self.assertNotIn("TvDialogStyle.apply(", settings + sheet)
        self.assertIn("TvUiTokens.TEXT_PRIMARY", settings)
        self.assertIn("static final int TEXT_PRIMARY = 0xFFFFFFFF", tokens)

    def test_quick_settings_and_wifi_keep_original_white_typography(self):
        quick = (JAVA / "QuickSettingsDialog.java").read_text(encoding="utf-8")
        wifi = (JAVA / "WifiSettingsDialog.java").read_text(encoding="utf-8")
        self.assertIn("PANEL_TEXT_PRIMARY = TvUiTokens.TEXT_PRIMARY", quick)
        self.assertIn("label.setTextColor(PANEL_TEXT_PRIMARY)", quick)
        self.assertIn("view.setTextColor(TvUiTokens.TEXT_PRIMARY)", wifi)
        self.assertIn("TvUiTokens.TEXT_PRIMARY, TvUiTokens.TEXT_PRIMARY", wifi)

    def test_popup_material_is_translucent_dark_silver_glass_not_opaque_matte(self):
        material = (JAVA / "UniversalGlassMaterial.java").read_text(encoding="utf-8")
        drawable = (JAVA / "UniversalGlassDrawable.java").read_text(encoding="utf-8")
        self.assertIn("PANEL_SHADE = 0x78151D25", material)
        self.assertIn("new UniversalGlassDrawable(owner, density, radiusDp, false, true)", material)
        for token in ("0x28FFFFFF", "0x14FFFFFF", "0x0AFFFFFF", "0x1E111A22",
                      "0xDFFFFFFF", "0x55FFFFFF", "0x38FFFFFF"):
            self.assertIn(token, drawable)
        self.assertIn("silverCyanIdentity || brightSilverPopup", drawable)
        self.assertIn("backdropFill.draw(canvas, owner, area, radius, 1f)", drawable)
        self.assertIn("Backdrop.watch(owner)", material)
        self.assertIn("UniversalGlassMaterial.panel(activity, content, density, TvUiTokens.POPUP_RADIUS_DP,", (JAVA / "WifiSettingsDialog.java").read_text(encoding="utf-8"))
        self.assertIn("getBoolean(\"glass_effects_enabled\", true)", material)

    def test_wifi_and_quick_settings_share_panel_material_without_layout_or_focus_rewire(self):
        wifi = (JAVA / "WifiSettingsDialog.java").read_text(encoding="utf-8")
        quick = (JAVA / "QuickSettingsDialog.java").read_text(encoding="utf-8")
        self.assertIn("UniversalGlassMaterial.panel(activity, content, density, TvUiTokens.POPUP_RADIUS_DP,", wifi)
        self.assertIn("UniversalGlassMaterial.panel(activity, content, density, TvUiTokens.POPUP_RADIUS_DP,", quick)
        self.assertIn("new GliderFocusDrawable(control, glider, cornerRadiusDp * density)", quick)
        self.assertIn("QuickSettingsFocusGraph.connect(controls)", quick)
        self.assertIn("QuickSettingsFocusGraph", quick)
        self.assertNotIn("UniversalGlassMaterial.drawPointer(", wifi)
        self.assertNotIn("pointer.setTag", wifi)

    def test_settings_sidebar_uses_one_bounded_focus_cursor_only(self):
        settings = (JAVA / "ModernSettingsDialog.java").read_text(encoding="utf-8")
        cursor = (JAVA / "SettingsFocusCursorDrawable.java").read_text(encoding="utf-8")
        tokens = (JAVA / "TvUiTokens.java").read_text(encoding="utf-8")
        self.assertIn("new SettingsFocusCursorDrawable(density, TvUiTokens.NAV_ROW_RADIUS_DP)", settings)
        self.assertEqual(1, settings.count("new SettingsFocusCursorDrawable("), "every category has the same cursor")
        selection_block = settings[settings.index("Runnable updateSidebarSelection"):settings.index("View[] activeSidebarView")]
        self.assertNotIn("pcBg.setStroke", selection_block)
        self.assertNotIn("rbg.setStroke", selection_block)
        self.assertNotIn("SettingsNavFocusDrawable", settings)
        self.assertNotIn("bg_tv_focus_outline", settings)
        self.assertFalse((JAVA / "SettingsNavFocusDrawable.java").exists())
        self.assertFalse((ROOT / "launcher/app/src/main/res/drawable/bg_tv_focus_outline.xml").exists())
        self.assertIn("NAV_ROW_RADIUS_DP = 14f", tokens)
        self.assertIn("NAV_ROW_HEIGHT_DP = 52f", tokens)
        self.assertIn("NAV_ROW_BOTTOM_MARGIN_DP = 4f", tokens)
        self.assertIn("new GlassRim(1f * density", cursor)
        self.assertIn("silverCyanRim.paint.setStrokeWidth(1f * density)", cursor)
        self.assertIn("b.left + halfStroke", cursor)
        self.assertIn("radiusPx - halfStroke", cursor)
        self.assertIn("innerShape.inset(1.35f * density", cursor)

    def test_home_dock_and_capsule_material_remain_separate(self):
        dock = (JAVA / "DockDecoration.java").read_text(encoding="utf-8")
        drawable = (JAVA / "UniversalGlassDrawable.java").read_text(encoding="utf-8")
        self.assertIn("new UniversalGlassDrawable(density, 26f, true)", dock)
        self.assertIn("if (silverCyanIdentity)", drawable)
        self.assertIn("0xA650DDF2", drawable)


if __name__ == "__main__":
    unittest.main()
