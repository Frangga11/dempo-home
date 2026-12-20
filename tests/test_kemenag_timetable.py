"""The release build bundles a Kemenag timetable only when it passes the same checks the app makes."""
import datetime
import importlib.util
import pathlib
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
SPEC = importlib.util.spec_from_file_location("kemenag", ROOT / "tools/kemenag_timetable.py")
kemenag = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(kemenag)
PRAYER = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/PrayerTimes.java").read_text(encoding="utf-8")
WORKFLOW = (ROOT / ".github/workflows/release-signed.yml").read_text(encoding="utf-8")


def timetable(year):
    days, day = [], datetime.date(year, 1, 1)
    while day.year == year:
        days.append([day.isoformat(), "04:40", "05:55", "12:05", "15:25", "18:10", "19:20"])
        day += datetime.timedelta(days=1)
    return {"schema": 1, "country": "ID", "year": year, "official": True, "authority": {"id": "kemenag"},
            "region": {"id": "kota-pagar-alam", "tz": "Asia/Jakarta"},
            "fields": ["date", "fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"], "days": days}


class KemenagTimetableTest(unittest.TestCase):
    def test_a_complete_official_year_passes(self):
        self.assertEqual(kemenag.problems(timetable(2027), 2027), [])
        self.assertEqual(kemenag.problems(timetable(2028), 2028), [])  # leap year

    def test_anything_doubtful_is_refused(self):
        cases = {
            "wrong year": (timetable(2026), 2027),
            "unofficial": (dict(timetable(2027), official=False), 2027),
            "other city": (dict(timetable(2027), region={"id": "kota-palembang", "tz": "Asia/Jakarta"}), 2027),
            "other authority": (dict(timetable(2027), authority={"id": "jakim"}), 2027),
        }
        missing_day = timetable(2027)
        del missing_day["days"][40]
        cases["missing day"] = (missing_day, 2027)
        out_of_order = timetable(2027)
        out_of_order["days"][10][3] = "04:00"
        cases["times out of order"] = (out_of_order, 2027)
        bad_time = timetable(2027)
        bad_time["days"][5][6] = "7:20"
        cases["bad time"] = (bad_time, 2027)
        for name, (data, year) in cases.items():
            self.assertTrue(kemenag.problems(data, year), name)

    def test_the_app_reads_the_same_file_in_one_fixed_order(self):
        self.assertIn('"kemenag-kota-pagar-alam-" + year + ".json"', PRAYER)
        self.assertIn('BUNDLED_DIR = "prayer"', PRAYER)
        official = PRAYER.split("static JSONObject officialTimetable", 1)[1].split("\n    }\n", 1)[0]
        self.assertLess(official.index("bundledTimetable"), official.index("KEY_JSON"))
        self.assertIn("isValidIndonesiaTimetable(candidate, year)", PRAYER)

    def test_the_release_bundles_before_it_builds(self):
        self.assertIn("tools/kemenag_timetable.py --out launcher/app/src/main/assets/prayer", WORKFLOW)
        self.assertLess(WORKFLOW.index("kemenag_timetable.py"), WORKFLOW.index("assembleRelease"))


if __name__ == "__main__":
    unittest.main()
