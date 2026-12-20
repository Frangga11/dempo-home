#!/usr/bin/env python3
"""Fetch, check and bundle the official Kemenag RI prayer timetable for Kota Pagar Alam.

The release build runs this before assembling the APK, for this year and next. A year is bundled only when
its file passes the same checks the app makes (tests/test_kemenag_timetable.py): the full year, every date
in order, the five prayers and sunrise as HH:MM in rising order, and the source marked official, by Kemenag,
for kota-pagar-alam, in Asia/Jakarta. A year that is not published yet, or fails a check, is left out and
the app falls back to its own calculation for that year; the build never fails over it.

    python3 tools/kemenag_timetable.py --out launcher/app/src/main/assets/prayer [--year 2027 ...]
    python3 tools/kemenag_timetable.py --check path/to/kemenag-kota-pagar-alam-2027.json
"""
import argparse
import calendar
import datetime
import json
import os
import re
import sys
import urllib.request

SOURCE = "https://sajadah.org/api/v1/times/id/kota-pagar-alam/{year}.json"
FIELDS = ("date", "fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha")
TIME = re.compile(r"^(?:[01]\d|2[0-3]):[0-5]\d$")


def problems(data, year):
    """Every reason this timetable must not be used for that year; empty when it is fine."""
    found = []
    try:
        if data.get("schema") != 1:
            found.append("schema is not 1")
        if data.get("country") != "ID":
            found.append("country is not ID")
        if data.get("year") != year:
            found.append("year is %r, not %d" % (data.get("year"), year))
        if data.get("official") is not True:
            found.append("not marked official")
        if str(data.get("authority", {}).get("id", "")).lower() != "kemenag":
            found.append("authority is not kemenag")
        region = data.get("region", {})
        if str(region.get("id", "")).lower() != "kota-pagar-alam":
            found.append("region is not kota-pagar-alam")
        if region.get("tz") != "Asia/Jakarta":
            found.append("time zone is not Asia/Jakarta")
        fields = data.get("fields", [])
        index = {}
        for name in FIELDS:
            if name not in fields:
                found.append("field %s missing" % name)
            else:
                index[name] = fields.index(name)
        if found:
            return found
        days = data.get("days", [])
        expected_days = 366 if calendar.isleap(year) else 365
        if len(days) != expected_days:
            return found + ["%d days, not %d" % (len(days), expected_days)]
        day = datetime.date(year, 1, 1)
        for row in days:
            if row[index["date"]] != day.isoformat():
                return found + ["date %s out of order (expected %s)" % (row[index["date"]], day.isoformat())]
            previous = -1
            for name in FIELDS[1:]:
                value = row[index[name]]
                if not TIME.match(str(value)):
                    return found + ["%s %s is not HH:MM: %r" % (day, name, value)]
                minute = int(value[:2]) * 60 + int(value[3:])
                if minute <= previous:
                    return found + ["%s %s is not after the time before it" % (day, name)]
                previous = minute
            day += datetime.timedelta(days=1)
    except (AttributeError, IndexError, KeyError, TypeError, ValueError) as error:
        found.append("unreadable: %s" % error)
    return found


def fetch(year):
    request = urllib.request.Request(SOURCE.format(year=year), headers={"User-Agent": "DempoHome-release"})
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.loads(response.read().decode("utf-8"))


def main(argv):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--out", help="assets folder to write kemenag-kota-pagar-alam-<year>.json into")
    parser.add_argument("--year", type=int, action="append", help="year to fetch (default: this year and next)")
    parser.add_argument("--check", help="only check this file and exit non-zero when it fails")
    args = parser.parse_args(argv)

    if args.check:
        with open(args.check, encoding="utf-8") as handle:
            data = json.load(handle)
        year = data.get("year") if isinstance(data.get("year"), int) else 0
        failed = problems(data, year)
        print(("FAIL: " + "; ".join(failed)) if failed else "OK: Kemenag %d, %d days" % (year, len(data["days"])))
        return 1 if failed else 0

    if not args.out:
        parser.error("--out is required unless --check is given")
    this_year = datetime.date.today().year
    years = args.year or [this_year, this_year + 1]
    os.makedirs(args.out, exist_ok=True)
    for year in years:
        try:
            data = fetch(year)
        except Exception as error:  # not published yet, or the source is down: the app calculates
            print("skip %d: %s" % (year, error))
            continue
        failed = problems(data, year)
        if failed:
            print("skip %d: %s" % (year, "; ".join(failed[:3])))
            continue
        path = os.path.join(args.out, "kemenag-kota-pagar-alam-%d.json" % year)
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(data, handle, ensure_ascii=False, separators=(",", ":"))
        print("bundled %d: %d days -> %s" % (year, len(data["days"]), path))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
