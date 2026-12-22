"""Reference implementation of the ML-BIC segmentation in docs/specs/track-segmentation.md.

One block of fitted locs in, segments out. It is a reference for test expectations, not app code.
"""
import numpy as np

ACC2SIG = 1 / 1.510
GRID = [0, .1, .2, .3, .4, .5, .6, .65, .7, .75, .8, .85, .9, .93]
MIN_LOCS = 3


def _cumsum(v):
    """Prefix sums with a leading zero row."""
    return np.concatenate([np.zeros((1,) + v.shape[1:]), np.cumsum(v, axis=0)])


def segment(x, t, sig, rho, min_stop=MIN_LOCS):
    """Exact O(m^2) DP for one rho. x (m,2) metres, t (m,) increasing times, sig (m,) metres, rho[i] = corr(i-1, i).

    Returns (segments, cost): segments are (first, end_exclusive, 'S' or 'M'), cost is RSS plus the (k + 1) ln m penalties.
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
        stop = yy - (u0 ** 2).sum(1) / q00 + 3 * np.log(m) + best[start]
        stop = np.where(length >= min_stop, stop, np.inf)
        det = q00 * q11 - q01 ** 2
        with np.errstate(divide='ignore', invalid='ignore'):
            explained = ((u0 ** 2).sum(1) * q11 - 2 * q01 * (u0 * u1).sum(1) + (u1 ** 2).sum(1) * q00) / det
            move = yy - explained + 5 * np.log(m) + best[start]
        move = np.where((length >= MIN_LOCS) & (det > 0), move, np.inf)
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


def run_ml(x, t, sig, min_stop=MIN_LOCS):
    """Chooses rho from GRID and the segmentation jointly. A block under 3 locs has no segment."""
    m = len(t)
    if m < MIN_LOCS:
        return []
    steps = np.diff(t) / np.median(np.diff(t))
    best = None
    for r in GRID:
        rho = np.zeros(m)
        rho[1:] = r ** steps
        segments, cost = segment(x, t, sig, rho, min_stop)
        cost += 2 * np.log(1 - rho[1:] ** 2).sum()
        if best is None or cost < best[0]:       # the smaller rho wins a tie
            best = (cost, segments)
    return best[1]
