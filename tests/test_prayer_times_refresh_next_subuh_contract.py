from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
PRAYER = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/PrayerTimes.java"
MAIN = ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java"

class PrayerTimesRefreshAndNextSubuhContract(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.prayer = PRAYER.read_text(encoding="utf-8")
        cls.main = MAIN.read_text(encoding="utf-8")

    def test_one_source_nothing_downloaded_or_stored(self):
        # Prayer times come only from the Kemenag method worked out on the TV: no network, no stored timetable.
        self.assertIn("KemenagHisab.minutes(", self.prayer)
        for gone in ("HttpURLConnection", "openConnection", "sajadah", "getAssets()", "JSONObject",
                     "putString(KEY_JSON"):
            self.assertNotIn(gone, self.prayer)
        # What older versions downloaded is removed once, to free the space.
        self.assertIn('"takwim_indonesia_annual"', self.prayer)
        self.assertIn("edit.remove(key)", self.prayer)

    def test_active_home_checks_for_monthly_or_annual_refresh(self):
        self.assertIn("PrayerTimes.syncIfDue(MainActivity.this, MainActivity.this::updatePrayerTimes);", self.main)
        self.assertIn("PrayerTimes.syncIfDue(this, this::updatePrayerTimes);", self.main)

    def test_all_prayer_views_use_shared_next_prayer_selection(self):
        self.assertGreaterEqual(self.prayer.count("findNextPrayerIndex(times, nowMs)"), 4)

    def test_after_isya_uses_tomorrow_subuh_in_prayer_rows(self):
        start = self.prayer.index("static PrayerItem[] getPrayerItems")
        end = self.prayer.index("static CharSequence getFormatted", start)
        block = self.prayer[start:end]
        self.assertIn("nextSubuhTime(times, getTomorrowTimes(context, now, times))", block)
        self.assertIn("displayTimes[0]", block)

if __name__ == "__main__":
    unittest.main()
