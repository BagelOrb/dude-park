#!/usr/bin/env python3
"""Turns the labelled tracks of Microsoft's GeoLife into files that the scenario tests score (docs/development/test-journeys.md).

Usage: scripts/geolife.py [<Geolife Trajectories 1.3.zip>]    without a zip it downloads it from Microsoft (300 MB), once

Writes one export file per person and day to app/build/real-tracks, only of the time that has a label. The licence allows
non-commercial use but no passing on: never commit the tracks, and never let CI upload or cache them. GeoLife has no accuracy
and no speed: the accuracy is a fixed guess, and the speed is worked out from the locs a few seconds before and after.
"""

import argparse
import hashlib
import json
import math
import re
import shutil
import urllib.request
import zipfile
from bisect import bisect_left
from collections import defaultdict
from datetime import datetime, timedelta, timezone
from pathlib import Path

CLASSES = {"walk": "ON_FOOT", "run": "ON_FOOT", "bike": "BICYCLE"} | dict.fromkeys(
    ["bus", "taxi", "car", "subway", "train", "airplane", "boat", "motorcycle"], "VEHICLE"
)
OUT = Path(__file__).resolve().parent.parent / "app/build/real-tracks"
URL = "https://download.microsoft.com/download/F/4/8/F4894AA5-FDBC-481E-9285-D5F8C4C4F039/Geolife%20Trajectories%201.3.zip"
SHA256 = "1107c5ac064d0a23c8d021a8736a77e53abc75b227062e6260342c6a8d86bdb6"
DOWNLOADED = Path.home() / ".cache/dude-park-geolife/geolife.zip"
DAYS = 1000
SECONDS = 20
ACCURACY_METERS = 15.0
MAX_GAP = timedelta(minutes=5)  # as the app's own detection.maxGapMinutes
SPEED_REACH = timedelta(seconds=15)


def when(text):
    return datetime.strptime(text.replace("/", "-"), "%Y-%m-%d %H:%M:%S").replace(tzinfo=timezone.utc)


def stamp(time):
    return time.strftime("%Y-%m-%dT%H:%M:%SZ")


def read_labels(text):
    """The labelled stretches (from, to, way of travelling), without overlaps."""
    rows = [line.strip().split("\t") for line in text.splitlines()[1:]]
    found = []
    for row in sorted((when(r[0]), when(r[1]), r[2]) for r in rows if len(r) == 3 and r[2] in CLASSES):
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


def thinned(locs):
    """The indexes of locs at least SECONDS apart, as the app would record them."""
    last = None
    for i, loc in enumerate(locs):
        if last is None or (loc[0] - last).total_seconds() >= SECONDS:
            last = loc[0]
            yield i


def tracked(labels, times):
    """The labels without the stretches in which nothing was recorded; [times] are in order."""
    found = []
    for start, end, by in labels:
        inside = [time for time in times if start <= time <= end]
        first = 0
        for i in range(1, len(inside) + 1):
            if i == len(inside) or inside[i] - inside[i - 1] > MAX_GAP:
                if inside[i - 1] > inside[first]:
                    found.append((inside[first], inside[i - 1], by))
                first = i
    return found


def export(locs, labels):
    fixes = []
    for i in thinned(locs):
        time, lat, lon = locs[i]
        fix = {"t": stamp(time), "lat": lat, "lon": lon, "acc": ACCURACY_METERS, "prov": "gps"}
        speed = speed_at(locs, i)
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
        "truth": [
            {"from": stamp(a), "to": stamp(b), "class": CLASSES[by], "by": by} for a, b, by in tracked(labels, [loc[0] for loc in locs])
        ],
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
            # A track file is named after its first loc, which can be on the day before.
            around = [(when(f"{day[:4]}-{day[4:6]}-{day[6:]} 00:00:00") + timedelta(days=n)).strftime("%Y%m%d") for n in (-1, 0, 1)]
            if near := sorted(name for one in around for name in tracks.get((person, one), [])):
                yield f"{person}-{day}", near, labels


def downloaded():
    """The zip from Microsoft, checked, so that the scores always belong to the same tracks."""
    if not DOWNLOADED.exists():
        DOWNLOADED.parent.mkdir(parents=True, exist_ok=True)
        part = DOWNLOADED.with_suffix(".part")
        with urllib.request.urlopen(URL, timeout=60) as source, part.open("wb") as target:
            shutil.copyfileobj(source, target, 1 << 20)
        with part.open("rb") as file:
            found = hashlib.file_digest(file, "sha256").hexdigest()
        if found != SHA256:
            raise SystemExit(f"{URL} isn't the file it was: SHA-256 {found}")
        part.rename(DOWNLOADED)
    return DOWNLOADED


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("zip", type=Path, nargs="?")
    args = parser.parse_args()

    OUT.mkdir(parents=True, exist_ok=True)
    for old in OUT.glob("*.json"):
        old.unlink()
    with zipfile.ZipFile(args.zip or downloaded()) as archive:
        days = list(labelled_days(archive))
        written = 0
        for name, tracks, labels in days[:: max(1, len(days) // DAYS)]:
            starts = [label[0] for label in labels]
            found = {}
            for track in tracks:
                for loc in read_locs(archive.read(track).decode()):
                    at = bisect_left(starts, loc[0] + timedelta(seconds=1)) - 1
                    if at >= 0 and loc[0] <= labels[at][1]:
                        found[loc[0]] = loc
            locs = [found[time] for time in sorted(found)]
            if len(locs) > 60:
                (OUT / f"{name}.json").write_text(json.dumps(export(locs, labels)))
                written += 1
    print(f"{written} of {len(days)} labelled days written to {OUT}")


if __name__ == "__main__":
    main()
