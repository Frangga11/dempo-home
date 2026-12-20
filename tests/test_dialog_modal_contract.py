"""Regression guard for the Settings search modal shared presentation contract."""
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "launcher" / "app" / "src" / "main" / "java" / "com" / "gathin" / "tvhome" / "ModernSettingsDialog.java"


class SettingsSearchModalContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.source = SOURCE.read_text(encoding="utf-8")

    def test_search_and_its_results_are_shared_popups(self):
        self.assertIn("SettingsSheet searchSheet = new SettingsSheet(activity, R.drawable.ic_search", self.source)
        self.assertIn("SettingsSheet results = new SettingsSheet(activity, R.drawable.ic_search", self.source)

    def test_settings_builds_no_dialog_of_its_own(self):
        self.assertEqual(1, self.source.count("new AlertDialog.Builder("), "only the settings popup itself")
        sheet = (SOURCE.parent / "SettingsSheet.java").read_text(encoding="utf-8")
        self.assertRegex(sheet, re.compile(r"dialog\.show\(\);\s*//[^\n]*\s*TvDialogStyle\.applyCustom\(dialog, context, widthDp, 0, 0\.5f\);\s*ModernSettingsDialog\.centreOnPage\(dialog\);"))


if __name__ == "__main__":
    unittest.main()
