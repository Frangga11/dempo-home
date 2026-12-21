#!/usr/bin/env python3
"""Fetch a full year of Kemenag RI prayer times for every kabupaten/kota (build time only, never on the TV).

The official schedule lives on bimasislam.kemenag.go.id (SIHAT), which has no API. api.myquran.com mirrors it
for all kab/kota; it is used here only to read the schedule once, and the result is checked against pages copied
from the official site (launcher/app/src/test/resources/kemenag). Output: one text file per kab/kota:

    # <id>\t<KAB./KOTA NAME>\t<PROVINSI>
    YYYY-MM-DD imsak subuh terbit dhuha dzuhur ashar maghrib isya

Usage: python3 tools/kemenag/fetch.py --year 2026 --out build/kemenag
Files already complete are skipped, so a stopped run resumes where it left off.
"""
import argparse
import json
import os
import sys
import time
import urllib.error
import urllib.request

BASE = "https://api.myquran.com/v3/sholat"
FIELDS = ["imsak", "subuh", "terbit", "dhuha", "dzuhur", "ashar", "maghrib", "isya"]


def get(url, tries=8):
    delay = 2.0
    for attempt in range(tries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "dempo-home-build/1.0"})
            with urllib.request.urlopen(req, timeout=30) as r:
                data = json.load(r)
            if not data.get("status"):
                raise ValueError("status false: %s" % data.get("message"))
            return data["data"]
        except (urllib.error.URLError, TimeoutError, ValueError, json.JSONDecodeError) as e:
            if attempt == tries - 1:
                raise
            print("  retry %d after %s: %s" % (attempt + 1, type(e).__name__, e), file=sys.stderr)
            time.sleep(delay)
            delay = min(delay * 2, 60)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--year", type=int, required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--pause", type=float, default=4.0, help="seconds between requests (the mirror allows ~15 a minute)")
    ap.add_argument("--minutes", type=float, default=0, help="stop cleanly after this long; a later run resumes")
    ap.add_argument("--only", help="comma-separated names to fetch (for a quick check)")
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    places = get(BASE + "/kabkota/semua")
    if args.only:
        wanted = {w.strip().upper() for w in args.only.split(",")}
        places = [p for p in places if p["lokasi"].upper() in wanted]
    print("%d kab/kota" % len(places))

    started = time.time()
    days_in_year = 366 if args.year % 4 == 0 else 365
    for n, p in enumerate(places, 1):
        path = os.path.join(args.out, p["id"] + ".txt")
        if os.path.exists(path) and sum(1 for l in open(path) if not l.startswith("#")) == days_in_year:
            continue
        if args.minutes and time.time() - started > args.minutes * 60:
            done = sum(1 for q in places if os.path.exists(os.path.join(args.out, q["id"] + ".txt")))
            print("Stopping for time: %d of %d done; run again to continue." % (done, len(places)))
            sys.exit(3)
        rows, prov, name = [], "", p["lokasi"]
        for month in range(1, 13):
            d = get("%s/jadwal/%s/%d-%02d" % (BASE, p["id"], args.year, month))
            time.sleep(args.pause)
            prov, name = d.get("prov", prov), d.get("kabko", name)
            for date in sorted(d["jadwal"]):
                j = d["jadwal"][date]
                rows.append(date + " " + " ".join(j[f] for f in FIELDS))
        if len(rows) != days_in_year:
            print("SKIP %s: %d days" % (name, len(rows)), file=sys.stderr)
            continue
        with open(path + ".part", "w") as f:
            f.write("# %s\t%s\t%s\n" % (p["id"], name, prov))
            f.write("\n".join(rows) + "\n")
        os.replace(path + ".part", path)
        print("%d/%d %s" % (n, len(places), name), flush=True)


if __name__ == "__main__":
    main()
