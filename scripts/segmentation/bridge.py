"""Reference for the whole T18 pipeline on small inputs: hidden and fitted locs, blocks, segmentation, then T12 bridging.

Use it to derive test expectations. Times are minutes, positions metres. Settings come from the app's defaults.json.

Usage: python3 scripts/segmentation/bridge.py [track.csv [hide_limit_metres]]
The CSV has one loc per line, minutes,north,east,accuracy (accuracy empty or left out: none). Without a file it prints two T12
cases. Without a hide limit nothing is hidden. For activity estimates, import pipeline().
"""
import json
import sys
from collections import namedtuple
from math import exp, expm1, log, log1p, tanh
from pathlib import Path

import numpy as np

from seg import ACC2SIG, run_ml

DEFAULTS = Path(__file__).resolve().parents[2] / 'app/src/main/assets/settings/defaults.json'
S = {d['key'].split('.')[1]: d['default'] for d in json.loads(DEFAULTS.read_text())['settings']}
MOVING = {'IN_VEHICLE', 'ON_BICYCLE', 'ON_FOOT', 'WALKING', 'RUNNING'}

Loc = namedtuple('Loc', 't north east acc', defaults=(0.0, 5.0))


def _known(loc):
    return loc.acc is not None and loc.acc > 0


class Period:
    def __init__(self, members, outliers=()):
        self.members, self.outliers = list(members), list(outliers)
        self.start, self.end = self.members[0].t, self.members[-1].t
        weights = [1 / (p.acc * ACC2SIG) ** 2 for p in self.members]
        total = sum(weights)
        self.north = sum(w * p.north for w, p in zip(weights, self.members)) / total
        self.east = sum(w * p.east for w, p in zip(weights, self.members)) / total
        tau = S['errorCorrelationMinutes']
        n_eff = 1 + sum(tanh((b.t - a.t) / (2 * tau)) for a, b in zip(self.members, self.members[1:]))
        self.variance = len(self.members) / (total * n_eff)
        self.count = len(self.members) + len(self.outliers)
        self.locs = self.members + self.outliers

    def bridged(self, after, between):
        return Period(self.members + after.members, self.outliers + after.outliers + between)


class Lone:
    def __init__(self, loc):
        self.start, self.locs, self.loc = loc.t, [loc], loc


def segment_items(shown):
    """The bridge items of the shown locs, in time order: Stops as periods, everything else as lone locs."""
    fitted, lone = [], []
    for loc in sorted(shown, key=lambda p: p.t):  # stable: input order among equal times
        usable = _known(loc) and loc.acc <= S['maxJoinAccuracyMeters']
        if usable and not (fitted and fitted[-1].t == loc.t):
            fitted.append(loc)
        else:
            lone.append(Lone(loc))
    blocks = []
    for loc in fitted:
        if not blocks or loc.t - blocks[-1][-1].t > S['maxGapMinutes']:
            blocks.append([])
        blocks[-1].append(loc)
    items = []
    for block in blocks:
        segments = run_ml(np.array([[p.east, p.north] for p in block], float), np.array([p.t for p in block], float),
                          np.array([p.acc * ACC2SIG for p in block], float))
        if not segments:
            items += [Lone(p) for p in block]
        for a, b, kind in segments:
            items += [Period(block[a:b])] if kind == 'S' else [Lone(p) for p in block[a:b]]
    return sorted(items + lone, key=lambda item: item.start)  # stable: a lone loc follows the Stop it lies in


def _distance2(a, b):
    return (a.north - b.north) ** 2 + (a.east - b.east) ** 2


def can_bridge(a, b, between, estimates):
    alpha = S['significancePercent'] / 100
    if _distance2(a, b) > -2 * log(alpha) * (a.variance + b.variance):
        return False
    if any(a.end < t < b.start and kind in MOVING and confidence >= S['movingConfidencePercent']
           for t, kind, confidence in estimates):
        return False
    tested = [p for p in between if _known(p)]
    if not tested:
        return True
    combined = a.bridged(b, [])
    z2 = max(_distance2(combined, p) / ((p.acc * ACC2SIG) ** 2 + combined.variance) for p in tested)
    n = a.count + b.count + len(tested)
    near = exp(-z2 / 2)
    if near >= 1:  # every loc at the mean: p = 1, and log1p(-1) would raise
        return True
    return -expm1(n * log1p(-near)) >= alpha  # Sidak


def bridge(items, hidden=(), estimates=()):
    items = list(items)
    i = 0
    while i < len(items):
        a = items[i]
        merged = False
        if isinstance(a, Period) and len(a.members) >= 2:
            for j in range(i + 1, len(items)):
                b = items[j]
                if b.start - a.end > S['maxBridgeGapMinutes']:
                    break
                if not isinstance(b, Period):
                    continue
                visible = [p for item in items[i + 1:j] for p in item.locs]
                unseen = [p for p in hidden if a.end < p.t < b.start]
                if can_bridge(a, b, visible + unseen, estimates):
                    items[i:j + 1] = [a.bridged(b, visible)]
                    merged = True
                    break
        if not merged:
            i += 1
    return items


def pipeline(locs, hide_limit=None, estimates=()):
    """The track: periods (stationary points) and lone locs. estimates are (minute, activity type, confidence)."""
    def is_hidden(p):
        return hide_limit is not None and not (_known(p) and p.acc <= hide_limit)

    return bridge(segment_items([p for p in locs if not is_hidden(p)]), [p for p in locs if is_hidden(p)], estimates)


def describe(points):
    return [f'stationary {p.start:g}-{p.end:g}: {p.count} locs, {len(p.outliers)} outliers' if isinstance(p, Period)
            else f'loc at {p.start:g}' for p in points]


def _still(start, end, count):
    return [Loc(start + (end - start) * i / (count - 1), 0.0) for i in range(count)]


if __name__ == '__main__':
    if len(sys.argv) > 1:
        rows = [(line.split(',') + [''])[:4] for line in Path(sys.argv[1]).read_text().splitlines() if line.strip()]
        cases = {sys.argv[1]: [Loc(float(r[0]), float(r[1]), float(r[2]), float(r[3]) if r[3].strip() else None) for r in rows]}
    else:
        cases = {
            'aLoneFixCanBeTheSecondPartOfABridge': _still(0, 4, 5) + [Loc(10, 0.0)],
            'twoVisibleOutliersNearTheSpotBetweenTheStopsMergeAsOutliers':
                _still(0, 4, 5) + [Loc(6, 12.0), Loc(8, -12.0)] + _still(10, 14, 5),
        }
    hide_limit = float(sys.argv[2]) if len(sys.argv) > 2 else None
    for name, locs in cases.items():
        print(name, *describe(pipeline(locs, hide_limit)), sep='\n  ')
