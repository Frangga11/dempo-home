"""Regression guards for F06 bilingual coverage and shared UI contracts."""
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "launcher" / "app" / "src" / "main" / "java" / "com" / "gathin" / "tvhome"
RES = ROOT / "launcher" / "app" / "src" / "main" / "res"


class F06LocalizationUiContractTest(unittest.TestCase):
    def test_manual_update_labels_use_localized_resources(self):
        def read_value(locale, key):
            root = ET.parse(RES / locale / "strings.xml").getroot()
            for node in root.findall("string"):
                if node.attrib.get("name") == key:
                    return node.text or ""
            self.fail(f"Missing {key} in {locale}")

        self.assertEqual(
            "Pembaruan diperiksa dan dipasang secara manual.",
            read_value("values-id", "ota_manual_update_status"),
        )
        self.assertEqual(
            "Updates are checked and installed manually.",
            read_value("values-en", "ota_manual_update_status"),
        )
        self.assertIn("Belum ada rilis publik", read_value("values-id", "update_no_release_yet"))
        self.assertIn("no public release yet", read_value("values-en", "update_no_release_yet"))
        source = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        self.assertIn("showManualUpdateDialog()", source)
        self.assertNotIn("showUpdateTimePickerDialog()", source)

    def test_weather_high_low_labels_use_localized_resource(self):
        source = (JAVA / "WeatherActivity.java").read_text(encoding="utf-8")
        self.assertIn(
            "getString(R.string.weather_high_low_summary, w.highTemp, w.lowTemp)",
            source,
        )
        self.assertNotIn('"H:%d°  L:%d°"', source)

    def test_known_locale_copy_is_correctly_assigned(self):
        def read_value(locale, key):
            root = ET.parse(RES / locale / "strings.xml").getroot()
            for node in root.findall("string"):
                if node.attrib.get("name") == key:
                    return node.text or ""
            self.fail(f"Missing {key} in {locale}")

        self.assertEqual(
            "Tekan OK untuk menutup popup.",
            read_value("values-id", "daily_ayah_navigation_hint"),
        )
        self.assertEqual(
            "Press OK to close the popup.",
            read_value("values-en", "daily_ayah_navigation_hint"),
        )
        self.assertEqual("Ayat Pilihan Harian", read_value("values-id", "daily_ayah_popup_title"))
        self.assertEqual("BACA AYAT LENGKAP  ›", read_value("values-id", "daily_ayah_open"))
        self.assertEqual("MAKSUDNYA", read_value("values-id", "daily_ayah_meaning_label"))
        self.assertEqual("Terjemahan belum tersedia.", read_value("values-id", "daily_ayah_translation_unavailable"))
        self.assertEqual("Daily Selected Verse", read_value("values-en", "daily_ayah_popup_title"))
        self.assertEqual("READ FULL VERSE  ›", read_value("values-en", "daily_ayah_open"))
        self.assertEqual("MEANING", read_value("values-en", "daily_ayah_meaning_label"))
        self.assertEqual("Translation is not available.", read_value("values-en", "daily_ayah_translation_unavailable"))
        self.assertEqual("Tutup", read_value("values-id", "daily_ayah_close"))
        self.assertEqual("Close", read_value("values-en", "daily_ayah_close"))
        self.assertEqual("Efek kaca", read_value("values-id", "glass_effect_setting_title"))

    def test_app_language_selector_and_platform_locale_are_bilingual(self):
        main = (JAVA / "MainActivity.java").read_text(encoding="utf-8")
        language = (JAVA / "AppLanguage.java").read_text(encoding="utf-8")
        self.assertIn("AppLanguage.LANG_ID", main)
        self.assertIn("AppLanguage.LANG_EN", main)
        self.assertIn("localeManager.getApplicationLocales()", language)
        self.assertIn("localeManager.setApplicationLocales", language)
        self.assertRegex(
            language,
            r"static String normalizeLanguage\(String language\)\s*\{\s*"
            r"return LANG_EN\.equalsIgnoreCase\(language\) \? LANG_EN : LANG_ID;",
        )

    def test_qr_upload_error_and_fallback_copy_is_locale_backed(self):
        wallpaper = (JAVA / "WallpaperUploadServer.java").read_text(encoding="utf-8")
        avatar = (JAVA / "AvatarUploadServer.java").read_text(encoding="utf-8")
        for key in (
            "avatar_error_header_too_large",
            "avatar_error_invalid_request",
            "avatar_error_session_expired",
            "avatar_error_not_found",
            "local_upload_error_busy",
            "wallpaper_error_low_storage",
            "wallpaper_error_size_limit",
            "wallpaper_error_store_failed",
            "wallpaper_error_thumbnail_request",
            "standby_page_cancelled_retry",
            "wallpaper_page_action_failed",
            "wallpaper_page_thumbnail_alt",
        ):
            self.assertIn(f"R.string.{key}", wallpaper)
        self.assertNotIn("Upload session expired or closed", wallpaper)
        self.assertNotIn("Server unavailable. Retry this photo.", wallpaper)
        self.assertNotIn("file saat ini dapat dicoba lagi", wallpaper)
        self.assertNotIn("xhr.statusText", wallpaper)
        self.assertIn("Locale.forLanguageTag(AppLanguage.getLanguage(context))", wallpaper)
        self.assertIn("htmlText(R.string.wallpaper_page_thumbnail_alt)", wallpaper)
        self.assertIn("localized(R.string.avatar_error_invalid_request)", avatar)
        self.assertNotIn('byte[] body = "Method Not Allowed"', avatar)

    def test_only_indonesian_and_english_are_advertised(self):
        locale_config = ET.parse(RES / "xml" / "locales_config.xml").getroot()
        android_name = "{http://schemas.android.com/apk/res/android}name"
        self.assertEqual(
            {"id", "en"},
            {node.attrib[android_name] for node in locale_config.findall("locale")},
        )

    def test_every_visible_activity_and_standby_service_wraps_locale_context(self):
        manifest = ET.parse(ROOT / "launcher" / "app" / "src" / "main" / "AndroidManifest.xml").getroot()
        app = manifest.find("application")
        android_name = "{http://schemas.android.com/apk/res/android}name"
        for activity in app.findall("activity"):
            name = activity.attrib[android_name]
            if name.endswith(".HomeSettingsActivity"):
                continue  # NoDisplay trampoline; it renders no user-facing UI.
            source_name = name.rsplit(".", 1)[-1] + ".java"
            source = (JAVA / source_name).read_text(encoding="utf-8")
            self.assertIn("LocaleContext.wrap(newBase)", source, name)
        dream = (JAVA / "ClockDream.java").read_text(encoding="utf-8")
        self.assertIn("LocaleContext.wrap(newBase)", dream)


if __name__ == "__main__":
    unittest.main()
