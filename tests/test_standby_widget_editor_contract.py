import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
MAIN = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java"
STANDBY = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/HomeStandby.java"
SETTINGS = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java"
EDITOR = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyWidgetEditor.java"


class StandbyWidgetEditorContractTest(unittest.TestCase):
    def test_editor_is_reached_from_layout_settings(self):
        self.assertIn("activity::showStandbyWidgetEditor", SETTINGS.read_text(encoding="utf-8"))
        self.assertIn("StandbyWidgetEditor.show", STANDBY.read_text(encoding="utf-8"))

    def test_editor_supports_move_save_cancel_and_reset(self):
        editor = EDITOR.read_text(encoding="utf-8")
        for token in ("KEYCODE_DPAD_LEFT", "KEYCODE_DPAD_RIGHT", "KEYCODE_DPAD_UP",
                      "KEYCODE_DPAD_DOWN", 'xKey(shape[0])', 'yKey(shape[0])', "R.string.widget_editor_save",
                      "R.string.widget_editor_cancel", "R.string.widget_editor_reset",
                      "dispatchKeyEvent", "selectedAction", "perform[0].run()"):
            self.assertIn(token, editor)
        self.assertNotIn("button.setOnKeyListener", editor)
        self.assertNotIn("overlay.setOnKeyListener", editor)

    def test_editor_uses_topmost_window_and_restores_preview_host(self):
        editor = EDITOR.read_text(encoding="utf-8")
        self.assertIn("new Dialog(activity)", editor)
        self.assertIn("originalParent.removeView(host)", editor)
        self.assertIn("originalParent.addView(host, index, originalParams)", editor)
        self.assertIn("FLAG_LAYOUT_IN_SCREEN", editor)

    def test_preview_dpad_exits_and_refresh_does_not_reset_widget(self):
        standby = STANDBY.read_text(encoding="utf-8")
        self.assertIn("StandbyPreviewWindow.show", standby)
        self.assertIn("standbyPhotoUriLoading", standby)
        self.assertIn("boolean stillCurrent", standby)
        photo_loader = standby.split("    private void updateNightstandPhoto() {", 1)[1].split("    void dismissScreensaver()", 1)[0]
        self.assertNotIn("screensaverActive", photo_loader)
        preview = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyPreviewWindow.java").read_text(encoding="utf-8")
        self.assertIn("KEYCODE_DPAD_LEFT", preview)
        self.assertIn("KEYCODE_DPAD_RIGHT", preview)
        self.assertIn("KEYCODE_DPAD_UP", preview)
        self.assertIn("KEYCODE_DPAD_DOWN", preview)
        self.assertIn("dispatchKeyEvent", preview)
        self.assertNotIn("preview.setOnKeyListener", preview)
        self.assertNotIn("content.setTranslationX(0f)", standby)
        self.assertNotIn("content.setTranslationY(0f)", standby)

    def test_android_sync_tab_reads_live_system_settings(self):
        java = SETTINGS.parent
        self.assertIn("ScreenTimesSettings.rows(", SETTINGS.read_text(encoding="utf-8"))
        times = (java / "ScreenTimes.java").read_text(encoding="utf-8")
        for key in ("secure screensaver_enabled", "secure screensaver_activate_on_sleep",
                    "secure screensaver_components", "system screen_off_timeout", "secure sleep_timeout"):
            self.assertIn('"' + key + '"', times)
        rows = (java / "ScreenTimesSettings.java").read_text(encoding="utf-8")
        self.assertIn("R.string.android_state_unreadable", rows)

    def test_the_tvs_times_change_only_when_a_person_asks(self):
        # Nothing writes them when Home starts: only the Standby page and the guide's one button.
        users = sorted(p.name for p in SETTINGS.parent.glob("*.java") if "ScreenTimes.apply(" in p.read_text(encoding="utf-8"))
        self.assertEqual(["ScreenTimesSettings.java", "SetupActivity.java"], users)

    def test_panel_uses_shared_silver_cyan_material(self):
        main = MAIN.read_text(encoding="utf-8")
        self.assertIn("UniversalGlassMaterial.homeCapsule(", main)
        self.assertNotIn("new int[]{0xEAF8FFFF, 0xDDEAF7FF, 0xD3DCEBFA}", main)
        self.assertNotIn("new int[]{0xEAF8FFFF, 0xDDEAF7FF, 0xD3DCEBFA}", STANDBY.read_text(encoding="utf-8"))

    def test_four_standby_widget_layouts_are_selectable_and_compact_is_default(self):
        settings = SETTINGS.read_text(encoding="utf-8")
        standby = STANDBY.read_text(encoding="utf-8")
        controller_path = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyWidgetLayoutController.java"
        controller = controller_path.read_text(encoding="utf-8")
        for token in ('"linear", "column", "bentang", "compact"', "R.string.standby_shape_title"):
            self.assertIn(token, settings)
        self.assertIn('getString("widget_layout", StandbyWidgetLayoutController.DEFAULT_SHAPE)', standby)
        self.assertIn("StandbyWidgetLayoutController.apply(", standby)
        for token in ("buildLinear(", "buildColumn(", "buildBentang(", "buildCompact(",
                      "refreshPalette(", "nightstandPrayerSchedule"):
            self.assertIn(token, controller)
        self.assertNotIn('putString("widget_shape"', settings)

    def test_widget_layout_controller_builds_each_shape_in_clear_glass(self):
        controller = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyWidgetLayoutController.java").read_text(encoding="utf-8")
        dream = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ClockDream.java").read_text(encoding="utf-8")
        self.assertIn("WeakHashMap<LinearLayout, Parts>", controller)
        self.assertIn("new StandbyGlass(", controller)
        # One reckoning for the countdown and the highlighted prayer, in 24-hour time.
        self.assertIn("static String duration(Context c, int minutes)", controller)
        self.assertIn('clock.setFormat24Hour("HH:mm")', controller)
        # Android's screensaver shows the chosen shape where it was put.
        self.assertIn("StandbyWidgetLayoutController.apply(this, (LinearLayout) content", dream)
        self.assertIn("StandbyWidgetLayoutController.place(content", dream)


if __name__ == "__main__":
    unittest.main()
