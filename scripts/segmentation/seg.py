"""Reference implementation of the segmentation in docs/specs/track-segmentation.md: the posterior of Stop and Move segments.

One block of fitted locs in, segments out. It is a reference for test expectations, not app code.

Steps (all exact, O(m^2) per value of rho):
1. the cost c of every segment as a Stop and as a Move (-2 ln of its marginal likelihood, position and velocity integrated out);
2. rho: the grid value with the largest marginal likelihood of the block, summed over all segmentations (forward pass);
3. P(Stop) of every loc: the posterior probability that it lies in a Stop, over all segmentations (forward-backward);
4. the labels: the runs of Stop (at least MIN_STOP locs) and Move (at least MIN_MOVE locs) that agree with P(Stop) best (O(m));
5. the segments: the most probable segmentation whose Stops lie in Stop runs and whose Moves lie in Move runs.
"""
import json
from pathlib import Path

import numpy as np

_DEFAULTS = Path(__file__).resolve().parents[2] / 'app/src/main/assets/settings/defaults.json'
_SETTINGS = {d['key']: d['default'] for d in json.loads(_DEFAULTS.read_text())['settings']}

ACC2SIG = 1 / 1.510
GRID = [0, .1, .2, .3, .4, .5, .6, .65, .7, .75, .8, .85, .9, .93]
MIN_MOVE = 3  # 2 locs fit a velocity exactly; 3 is the shortest run that can speak against a Move
# V, m/min: normal walking (about 5 km/h), the sd of a Move's velocity per axis.
WALK_SPEED = _SETTINGS.get('detection.walkingSpeedMetersPerMinute', 80)
# A segment's position prior has sd V * REACH_MINUTES per axis.
REACH_MINUTES = _SETTINGS.get('detection.positionReachMinutes', 30)
# The fewest locs of a Stop (the owner's choice).
MIN_STOP = _SETTINGS.get('detection.minStopLocs', 5)


def _cumsum(v):
    """Prefix sums with a leading zero row."""
    return np.concatenate([np.zeros((1,) + v.shape[1:]), np.cumsum(v, axis=0)])


def _lse(v):
    """ln sum exp, -inf for no finite term."""
    top = np.max(v) if len(v) else -np.inf
    return top + np.log(np.exp(v - top).sum()) if np.isfinite(top) else -np.inf


def costs(x, t, sig, rho):
    """The cost c of each segment [first, end): (stop, move), two (m+1, m+1) arrays, inf where the segment is too short.

    x (m,2) metres, t (m,) increasing times in minutes, sig (m,) metres, rho[i] = corr(i-1, i). c is -2 ln of the segment's
    marginal likelihood (with its type's prior 1/2) up to terms that depend on neither the segmentation nor rho.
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
    stop_cost = np.full((m + 1, m + 1), np.inf)
    move_cost = np.full((m + 1, m + 1), np.inf)
    for end in range(1, m + 1):
        start = np.arange(end)
        q00 = q00s[end] - q00s[start]
        q01 = q01s[end] - q01s[start]
        q11 = q11s[end] - q11s[start]
        u0 = u0s[end] - u0s[start]
        u1 = u1s[end] - u1s[start]
        yy = yys[end] - yys[start]
        length = end - start
        with np.errstate(divide='ignore', invalid='ignore'):  # a 1-loc segment may have Q00 = 0; it is masked below
            # position integrated out (broad Gaussian prior), 2 ln 2 = segment type
            stop = yy - (u0 ** 2).sum(1) / q00 + 2 * np.log1p(sp2 * q00) + 2 * np.log(2)
            # velocity integrated out too, with prior N(0, V^2) per axis
            spread = np.maximum(q11 - q01 ** 2 / q00, 0)
            slope = u1 - u0 * (q01 / q00)[:, None]
            move = stop - (slope ** 2).sum(1) / (spread + 1 / sv2) + 2 * np.log1p(sv2 * spread)
        stop_cost[start, end] = np.where(length >= MIN_STOP, stop, np.inf)
        move_cost[start, end] = np.where(length >= MIN_MOVE, move, np.inf)
    return stop_cost, move_cost


def correlations(t, r):
    """rho_i = r^(dt_i / dt_med), 0 for loc 0."""
    steps = np.diff(t) / np.median(np.diff(t))
    rho = np.zeros(len(t))
    rho[1:] = r ** steps
    return rho


def forward(stop_cost, move_cost):
    """f[j] = ln of the sum over all segmentations of locs [0, j) of exp(-c/2) over their segments."""
    m = len(stop_cost) - 1
    f = np.full(m + 1, -np.inf)
    f[0] = 0.0
    for end in range(1, m + 1):
        f[end] = _lse(np.r_[f[:end] - stop_cost[:end, end] / 2, f[:end] - move_cost[:end, end] / 2])
    return f


def stop_probability(stop_cost, move_cost, f):
    """P(Stop) of each loc: the posterior probability, over all segmentations, that it lies in a Stop."""
    m = len(stop_cost) - 1
    b = np.full(m + 1, -np.inf)
    b[m] = 0.0
    for first in range(m - 1, -1, -1):
        b[first] = _lse(np.r_[b[first + 1:] - stop_cost[first, first + 1:] / 2,
                              b[first + 1:] - move_cost[first, first + 1:] / 2])
    with np.errstate(invalid='ignore'):
        exact = np.exp(f[:, None] - stop_cost / 2 + b[None, :] - f[m])  # P(a Stop is exactly [first, end))
    exact[~np.isfinite(exact)] = 0.0
    change = exact.sum(1) - exact.sum(0)  # a Stop starting at a loc adds, one ending before it takes away
    return np.cumsum(change)[:m]


def labels(p_stop):
    """'S' or 'M' per loc, in runs of at least MIN_STOP Stop locs and MIN_MOVE Move locs, that maximise the expected number of
    locs labelled right: the sum of P(Stop) over Stop locs and of 1 - P(Stop) over Move locs.

    O(m) with running maxima. For each end, a run ending there starts where its prefix is best (the earliest such start on a
    tie); a Stop run is taken only when it beats the Move run strictly.
    """
    m = len(p_stop)
    gain = _cumsum(2 * p_stop - 1)  # what labelling locs Stop instead of Move adds
    best = np.full(m + 1, -np.inf)
    best[0] = 0.0
    back = [None] * (m + 1)
    move_from, stop_from = None, None  # the best start so far of a Move run and of a Stop run
    for end in range(MIN_MOVE, m + 1):
        i = end - MIN_MOVE
        if move_from is None or best[i] > best[move_from]:
            move_from = i
        best[end], back[end] = best[move_from], (move_from, 'M')
        if end >= MIN_STOP:
            i = end - MIN_STOP
            if stop_from is None or best[i] - gain[i] > best[stop_from] - gain[stop_from]:
                stop_from = i
            run = best[stop_from] + gain[end] - gain[stop_from]
            if run > best[end]:
                best[end], back[end] = run, (stop_from, 'S')
    out = [''] * m
    end = m
    while end > 0:
        first, kind = back[end]
        out[first:end] = [kind] * (end - first)
        end = first
    return out


def segment(stop_cost, move_cost, kinds):
    """The segmentation with the lowest sum of c whose Stops cover only 'S' locs and whose Moves only 'M' locs.

    Returns (segments, cost): segments are (first, end_exclusive, 'S' or 'M'). On a tie the earlier start wins.
    """
    m = len(stop_cost) - 1
    best = np.full(m + 1, np.inf)
    best[0] = 0.0
    back = [None] * (m + 1)
    run_first = 0  # the first loc of the run of equal labels that loc end - 1 lies in
    for end in range(1, m + 1):
        kind = kinds[end - 1]
        if end > 1 and kind != kinds[end - 2]:
            run_first = end - 1
        cost = (stop_cost if kind == 'S' else move_cost)[run_first:end, end] + best[run_first:end]
        i = int(np.argmin(cost))
        best[end], back[end] = cost[i], (run_first + i, kind)
    segments = []
    end = m
    while end > 0:
        first, kind = back[end]
        segments.append((first, end, kind))
        end = first
    return segments[::-1], best[m]


def fit(x, t, sig):
    """(segments, rho, z, p_stop) of one block; a block of fewer than MIN_MOVE locs has no segment (None for the rest).

    rho is the grid value with the largest marginal likelihood of the block, summed over all segmentations (the smaller rho
    on a tie); z is -2 ln of that marginal likelihood, with the log-determinant of the whitening.
    """
    m = len(t)
    if m < min(MIN_STOP, MIN_MOVE):
        return [], None, None, None
    best = None
    for r in GRID:
        rho = correlations(t, r)
        stop_cost, move_cost = costs(x, t, sig, rho)
        f = forward(stop_cost, move_cost)
        z = -2 * f[m] + 2 * np.log(1 - rho[1:] ** 2).sum()
        if best is None or z < best[0]:
            best = (z, r, stop_cost, move_cost, f)
    z, r, stop_cost, move_cost, f = best
    p_stop = stop_probability(stop_cost, move_cost, f)
    if m < MIN_STOP:  # too short for a Stop: one Move, even where several would be cheaper
        return [(0, m, 'M')], r, z, p_stop
    segments, _ = segment(stop_cost, move_cost, labels(p_stop))
    return segments, r, z, p_stop


def run_ml(x, t, sig):
    """The segments of one block: (first, end_exclusive, 'S' or 'M')."""
    return fit(x, t, sig)[0]
