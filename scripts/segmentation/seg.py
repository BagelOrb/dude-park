"""Reference implementation of the segmentation in docs/specs/track-segmentation.md: the marginal likelihood of Stop and Move segments.

One block of fitted locs in, segments out. It is a reference for test expectations, not app code.
"""
import json
from pathlib import Path

import numpy as np

_DEFAULTS = Path(__file__).resolve().parents[2] / 'app/src/main/assets/settings/defaults.json'
_SETTINGS = {d['key']: d['default'] for d in json.loads(_DEFAULTS.read_text())['settings']}

ACC2SIG = 1 / 1.510
GRID = [0, .1, .2, .3, .4, .5, .6, .65, .7, .75, .8, .85, .9, .93]
MIN_LOCS = 3
# The settings come from the app's defaults.json; until the app has the two T18 keys, the spec's defaults apply.
# V, m/min: normal walking (about 5 km/h), the sd of a Move's velocity per axis.
WALK_SPEED = _SETTINGS.get('detection.walkingSpeedMetersPerMinute', 80)
# A segment's position prior has sd V * REACH_MINUTES per axis.
REACH_MINUTES = _SETTINGS.get('detection.positionReachMinutes', 30)


def _cumsum(v):
    """Prefix sums with a leading zero row."""
    return np.concatenate([np.zeros((1,) + v.shape[1:]), np.cumsum(v, axis=0)])


def segment(x, t, sig, rho):
    """Exact O(m^2) DP for one rho. x (m,2) metres, t (m,) increasing times in minutes, sig (m,) metres, rho[i] = corr(i-1, i).

    Returns (segments, cost): segments are (first, end_exclusive, 'S' or 'M'), cost is -2 ln of the marginal likelihood up to
    terms that do not depend on the segmentation or rho (rho's log-determinant is added in run_ml).
    """
    m = len(t)
    t = t - t.mean()
    # Whiten the whole block; loc 0 stays unwhitened.
    a = 1.0 / sig
    s = np.sqrt(1 - rho[1:] ** 2)
    r0 = a.copy()
    r1 = t * a
    y = x * a[:, None]
    r0[1:] = (a[1:] - rho[1:] * a[:-1]) / s
    r1[1:] = (t[1:] * a[1:] - rho[1:] * t[:-1] * a[:-1]) / s
    y[1:] = (x[1:] * a[1:, None] - rho[1:, None] * x[:-1] * a[:-1, None]) / s[:, None]
    q00s, q01s, q11s = _cumsum(r0 * r0), _cumsum(r0 * r1), _cumsum(r1 * r1)
    u0s, u1s = _cumsum(r0[:, None] * y), _cumsum(r1[:, None] * y)
    yys = _cumsum((y * y).sum(1))

    sp2 = (WALK_SPEED * REACH_MINUTES) ** 2
    sv2 = WALK_SPEED ** 2
    best = np.full(m + 1, np.inf)
    best[0] = 0.0
    back = [None] * (m + 1)
    for end in range(1, m + 1):
        start = np.arange(end)
        q00 = q00s[end] - q00s[start]
        q01 = q01s[end] - q01s[start]
        q11 = q11s[end] - q11s[start]
        u0 = u0s[end] - u0s[start]
        u1 = u1s[end] - u1s[start]
        yy = yys[end] - yys[start]
        length = end - start
        # position integrated out (broad Gaussian prior), 2 ln 2 = segment type
        stop = yy - (u0 ** 2).sum(1) / q00 + 2 * np.log1p(sp2 * q00) + 2 * np.log(2)
        # velocity integrated out too, with prior N(0, V^2) per axis
        spread = np.maximum(q11 - q01 ** 2 / q00, 0)
        slope = u1 - u0 * (q01 / q00)[:, None]
        move = stop - (slope ** 2).sum(1) / (spread + 1 / sv2) + 2 * np.log1p(sv2 * spread) + best[start]
        stop = np.where(length >= MIN_LOCS, stop + best[start], np.inf)
        move = np.where(length >= MIN_LOCS, move, np.inf)
        i, j = np.argmin(stop), np.argmin(move)  # the earlier start wins a tie
        if stop[i] <= move[j]:                   # Stop beats Move on a tie
            best[end], back[end] = stop[i], (int(i), 'S')
        else:
            best[end], back[end] = move[j], (int(j), 'M')
    segments = []
    end = m
    while end > 0 and back[end] is not None and np.isfinite(best[end]):
        start, kind = back[end]
        segments.append((start, end, kind))
        end = start
    return segments[::-1], best[m]


def run_ml(x, t, sig):
    """Chooses rho from GRID and the segmentation jointly. A block under 3 locs has no segment."""
    m = len(t)
    if m < MIN_LOCS:
        return []
    steps = np.diff(t) / np.median(np.diff(t))
    best = None
    for r in GRID:
        rho = np.zeros(m)
        rho[1:] = r ** steps
        segments, cost = segment(x, t, sig, rho)
        cost += 2 * np.log(1 - rho[1:] ** 2).sum()
        if best is None or cost < best[0]:       # the smaller rho wins a tie
            best = (cost, segments)
    return best[1]
