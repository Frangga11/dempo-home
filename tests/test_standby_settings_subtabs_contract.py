import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SETTINGS = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java"
MAIN = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java"
STANDBY = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/HomeStandby.java"
COORDINATOR = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyCoordinator.java"
UPLOAD = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/WallpaperUploadServer.java"


class StandbySettingsSubtabsContractTest(unittest.TestCase):
    def test_four_subtabs_and_qr_upload_are_wired(self):
        settings = SETTINGS.read_text(encoding="utf-8")
        for subtab in ("general", "photos", "layout", "android"):
            self.assertIn("R.string.standby_subtab_" + subtab, settings)
        self.assertIn("activity::showStandbyUploadQrDialog", settings)
        self.assertNotIn("activity::pickStandbyPhotos", settings)

    def test_enable_switch_controls_the_single_idle_coordinator(self):
        settings = SETTINGS.read_text(encoding="utf-8")
        coordinator = COORDINATOR.read_text(encoding="utf-8")
        main = MAIN.read_text(encoding="utf-8")
        self.assertIn('"standby_enabled"', settings)
        self.assertIn("activity.onStandbyEnabledChanged()", settings)
        self.assertIn("onStandbySettingChanged()", main)
        self.assertIn("isStandbyEnabled()", coordinator)

    def test_layout_preferences_are_persisted_and_applied(self):
        settings = SETTINGS.read_text(encoding="utf-8")
        standby = STANDBY.read_text(encoding="utf-8")
        editor = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyWidgetEditor.java").read_text(encoding="utf-8")
        self.assertIn('StandbyWidgetLayoutController.xKey(shape[0])', editor)
        self.assertIn('StandbyWidgetLayoutController.yKey(shape[0])', editor)
        self.assertIn('"widget_layout"', settings)
        for shape in ("linear", "column", "wide", "compact"):
            self.assertIn("R.string.standby_shape_" + shape, settings)
        self.assertIn("applyStandbyPanelPreferences()", standby)
        controller = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/StandbyWidgetLayoutController.java").read_text(encoding="utf-8")
        self.assertIn("new StandbyGlass(", controller)  # clear frosted glass, from the picture behind
        self.assertIn("StandbyWidgetLayoutController.apply(", standby)
        self.assertIn("Gravity.TOP | Gravity.START", standby)

    def test_subtabs_are_compact_and_dpad_navigation_is_explicit(self):
        settings = SETTINGS.read_text(encoding="utf-8")
        # Left and Right follow the strip itself; the popup's one set of rules owns its edges.
        self.assertIn('tabView.setTag("settings.subtab")', settings)
        self.assertIn('KEYCODE_DPAD_DOWN', settings)
        self.assertIn('KEYCODE_DPAD_UP', settings)
        self.assertIn('control.setNextFocusUpId', settings)
        self.assertIn('subtabViews[selectedIndex].setNextFocusDownId', settings)
        self.assertIn('collectFocusableAfter(rightContent, tabStrip, standbyControls)', settings)

    def test_qr_server_stores_photo_before_reporting_success(self):
        upload = UPLOAD.read_text(encoding="utf-8")
        self.assertIn("handleStandbyUpload(client, in, out, lines)", upload)
        self.assertIn("StandbyPhotoStore.addUploadedFile(context, storedFile)", upload)
        self.assertIn("listener.onStandbyUploaded(storedFile)", upload)
        self.assertIn("standbyUploadResponseStatus(uploadResult)", upload)


if __name__ == "__main__":
    unittest.main()
