#!/usr/bin/env python3
"""Turns the labelled tracks of Microsoft's GeoLife into files that the scenario tests score (docs/development/test-journeys.md).

Usage: scripts/geolife.py <Geolife Trajectories 1.3.zip> [--files 300] [--seconds 20] [--no-speeds]

Writes one export file per person and day to app/build/real-tracks, only of the time that has a label. The licence allows
non-commercial use but no passing on: never commit the tracks. GeoLife has no accuracy and no speed: the accuracy is a
fixed guess, and the speed is worked out from the locs a few seconds before and after.
"""

import argparse
import json
import math
import re
import zipfile
from bisect import bisect_left
from collections import defaultdict
from datetime import datetime, timedelta, timezone
from pathlib import Path

CLASSES = {"walk": "ON_FOOT", "run": "ON_FOOT", "bike": "BICYCLE"} | dict.fromkeys(
    ["bus", "taxi", "car", "subway", "train", "airplane", "boat", "motorcycle"], "VEHICLE"
)
OUT = Path(__file__).resolve().parent.parent / "app/build/real-tracks"
ACCURACY_METERS = 15.0
SPEED_REACH = timedelta(seconds=15)


def when(text):
    return datetime.strptime(text.replace("/", "-"), "%Y-%m-%d %H:%M:%S").replace(tzinfo=timezone.utc)


def stamp(time):
    return time.strftime("%Y-%m-%dT%H:%M:%SZ")


def read_labels(text):
    """The labelled stretches (from, to, class), without overlaps."""
    rows = [line.strip().split("\t") for line in text.splitlines()[1:]]
    found = []
    for row in sorted((when(r[0]), when(r[1]), CLASSES[r[2]]) for r in rows if len(r) == 3 and r[2] in CLASSES):
        if row[0] < row[1] and (not found or row[0] >= found[-1][1]):
            found.append(row)
    return found


def read_locs(text):
    for line in text.splitlines()[6:]:
        lat, lon, _, _, _, day, clock = line.split(",")
        if abs(float(lat)) <= 90:
            yield when(f"{day} {clock}"), float(lat), float(lon)


def meters(a, b):
    east = math.radians(b[2] - a[2]) * math.cos(math.radians((a[1] + b[1]) / 2))
    return 6371000 * math.hypot(east, math.radians(b[1] - a[1]))


def speed_at(locs, i):
    """Metres per second between the neighbours of loc i, or None when they are too far apart in time."""
    if not 0 < i < len(locs) - 1:
        return None
    a, b = locs[i - 1], locs[i + 1]
    if b[0] <= a[0] or b[0] - a[0] > SPEED_REACH:
        return None
    return round(meters(a, b) / (b[0] - a[0]).total_seconds(), 2)


def thinned(locs, seconds):
    """The indexes of locs at least so many seconds apart, as the app would record them."""
    last = None
    for i, loc in enumerate(locs):
        if last is None or (loc[0] - last).total_seconds() >= seconds:
            last = loc[0]
            yield i


def export(locs, labels, args):
    fixes = []
    for i in thinned(locs, args.seconds):
        time, lat, lon = locs[i]
        fix = {"t": stamp(time), "lat": lat, "lon": lon, "acc": ACCURACY_METERS, "prov": "gps"}
        speed = speed_at(locs, i) if args.speeds else None
        fixes.append(fix if speed is None else fix | {"spd": speed})
    return {
        "format": "dudepark-export",
        "formatVersion": 2,
        "exportedAt": stamp(locs[-1][0]),
        "app": {"versionName": "geolife", "versionCode": 0, "commit": "geolife", "databaseVersion": 0},
        "device": {"model": "GeoLife", "androidApi": 0},
        "timeZone": "Asia/Shanghai",
        "range": {"from": None, "to": None, "choice": "all"},
        "fixes": fixes,
        "activityEstimates": [],
        "truth": [{"from": stamp(a), "to": stamp(b), "class": name} for a, b, name in labels],
    }


def labelled_days(archive):
    """Per person and day with labels: the names of its track files and its labels."""
    names = archive.namelist()
    tracks = defaultdict(list)
    for name in names:
        if match := re.search(r"/(\d{3})/Trajectory/(\d{8})\d{6}\.plt$", name):
            tracks[match[1], match[2]].append(name)
    for name in sorted(n for n in names if n.endswith("/labels.txt")):
        person = name.split("/")[-2]
        days = defaultdict(list)
        for label in read_labels(archive.read(name).decode()):
            days[label[0].strftime("%Y%m%d")].append(label)
        for day, labels in days.items():
            if tracks[person, day]:
                yield f"{person}-{day}", sorted(tracks[person, day]), labels


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("zip", type=Path)
    parser.add_argument("--files", type=int, default=300, help="how many days, spread evenly over all there are")
    parser.add_argument("--seconds", type=int, default=20, help="the time between two locs")
    parser.add_argument("--no-speeds", dest="speeds", action="store_false")
    args = parser.parse_args()

    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.json"):
        old.unlink()
    with zipfile.ZipFile(args.zip) as archive:
        days = list(labelled_days(archive))
        written = 0
        for name, tracks, labels in days[:: max(1, len(days) // args.files)]:
            starts = [label[0] for label in labels]
            found = {}
            for track in tracks:
                for loc in read_locs(archive.read(track).decode()):
                    at = bisect_left(starts, loc[0] + timedelta(seconds=1)) - 1
                    if at >= 0 and loc[0] <= labels[at][1]:
                        found[loc[0]] = loc
            locs = [found[time] for time in sorted(found)]
            if len(locs) > 60:
                (OUT / f"{name}.json").write_text(json.dumps(export(locs, labels, args)))
                written += 1
    print(f"{written} of {len(days)} labelled days written to {OUT}")


if __name__ == "__main__":
    main()
