#!/usr/bin/env python3
"""Check the fetched schedule against pages copied by hand from the official site (test resources).

Every official row found in launcher/app/src/test/resources/kemenag must equal the fetched row for that
kab/kota and date, time by time. Exit 1 on any difference.
"""
import datetime as dt
import glob
import os
import re
import sys

fetched_dir, official_dir = sys.argv[1], sys.argv[2]
by_name = {}
for path in glob.glob(os.path.join(fetched_dir, "*.txt")):
    with open(path) as f:
        name = f.readline()[2:].split("\t")[1].strip().upper()
        by_name[name] = {l.split()[0]: l.split()[1:] for l in f if l.strip()}

checked = bad = 0
for path in sorted(glob.glob(os.path.join(official_dir, "*.txt"))):
    name = re.sub(r"-\d{4}-\d{2}\.txt$", "", os.path.basename(path)).replace("-", " ").upper()
    rows = by_name.get(name)
    if rows is None:
        print("MISSING %s in fetched data" % name)
        bad += 1
        continue
    for line in open(path):
        if line.startswith("#") or not line.strip():
            continue
        p = line.split()
        date = dt.datetime.strptime(p[0], "%d/%m/%Y").date().isoformat()
        checked += 1
        if rows.get(date) != p[1:]:
            bad += 1
            print("DIFF %s %s official %s fetched %s" % (name, date, p[1:], rows.get(date)))
print("%d official days checked, %d differ" % (checked, bad))
sys.exit(1 if bad else 0)
