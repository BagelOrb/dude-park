"""Seeded case generators and success criteria of the required simulation tests (docs/specs/track-segmentation.md).

1 loc/min (the app's default, tracking.fixIntervalSeconds = 60) unless a case says otherwise; each case returns (x, t, sig): metres (n,2), minutes (n,), sigma per axis in metres (n,).
Walking speeds: a stroll (Dutch "slenteren") is 40 m/min, normal walking 80 m/min.
"""
import numpy as np

from seg import ACC2SIG, run_ml

STROLL, NORMAL = 40, 80


def noise(rng, n, sigma, r):
    """AR(1) noise per axis with correlation r between successive locs."""
    e = np.zeros((n, 2))
    e[0] = rng.normal(size=2) * sigma
    for i in range(1, n):
        e[i] = r * e[i - 1] + np.sqrt(1 - r * r) * sigma * rng.normal(size=2)
    return e


def still(seed, n, r):
    """A still phone at +-15 m."""
    rng = np.random.default_rng(seed)
    sigma = 15 * ACC2SIG
    return np.array([100., 50.]) + noise(rng, n, sigma, r), np.arange(n) * 1.0, np.full(n, sigma)


def straight_walk(seed, speed, n=20):
    """Case (a): +-40 m, independent noise."""
    rng = np.random.default_rng(seed)
    sigma = 40 * ACC2SIG
    t = np.arange(n) * 1.0
    return np.c_[speed * t, 0 * t] + noise(rng, n, sigma, 0.0), t, np.full(n, sigma)


def stop_walk_stop(seed, walk_locs, speed, r):
    """Cases (b) and (d): 30 locs still, the walk, 30 locs still, at +-15 m."""
    rng = np.random.default_rng(seed)
    sigma = 15 * ACC2SIG
    n = 30 + walk_locs + 30
    p = np.zeros((n, 2))
    p[30:30 + walk_locs, 0] = speed * (np.arange(walk_locs) + 1)
    p[30 + walk_locs:, 0] = speed * (walk_locs + 1)
    return p + noise(rng, n, sigma, r), np.arange(n) * 1.0, np.full(n, sigma)


def pause(seed, pause_locs, speed, r):
    """10 locs walking, a pause, 10 locs walking, in a straight line at +-15 m."""
    rng = np.random.default_rng(seed)
    sigma = 15 * ACC2SIG
    step = np.r_[np.full(10, speed), np.zeros(pause_locs), np.full(10, speed)]
    m = len(step)
    return np.c_[np.cumsum(step), 0 * step] + noise(rng, m, sigma, r), np.arange(m) * 1.0, np.full(m, sigma)


def city_block(seed, r):
    """20-30 locs at one speed between stroll and normal, 4-6 right-angle turns, +-15 to 40 m per loc."""
    rng = np.random.default_rng(seed)
    n = int(rng.integers(20, 31))
    turns = int(rng.integers(4, 7))
    while True:
        turn_at = np.sort(rng.choice(np.arange(3, n - 2), turns, replace=False))
        if np.all(np.diff(turn_at) >= 2):
            break
    speed = rng.uniform(STROLL, NORMAL)
    heading = rng.uniform(0, 2 * np.pi)
    p = np.zeros((n, 2))
    sigma = rng.uniform(15, 40, n) * ACC2SIG
    for i in range(1, n):
        if i in turn_at:
            heading += rng.choice([-1, 1]) * np.pi / 2
        p[i] = p[i - 1] + speed * np.array([np.cos(heading), np.sin(heading)])
    u = noise(rng, n, 1.0, r)  # standardised error, then scaled per loc
    return p + u * sigma[:, None], np.arange(n) * 1.0, sigma


def street_walk(seed, speed, r, accuracy=(5, 25), error_scale=1.0, interval=1.0):
    """A walk of 2-20 min (uniform) through streets: straight legs of 1-4 min (uniform), right-angle turns left or right.

    One loc every `interval` minutes from the start, accuracy uniform in `accuracy` metres per loc. The error is AR(1) on the
    standardised error with correlation r per minute (r ** interval between successive locs), times error_scale * sigma_i:
    error_scale 1.5 is a phone whose accuracy is optimistic.
    """
    rng = np.random.default_rng(seed)
    duration = rng.uniform(2, 20)
    t = np.arange(int(np.floor(duration / interval + 1e-9)) + 1) * interval
    n = len(t)
    heading = rng.uniform(0, 2 * np.pi)
    turn = rng.uniform(1, 4)
    p = np.zeros((n, 2))
    for i in range(1, n):
        at, here = t[i - 1], p[i - 1].copy()
        while turn < t[i]:
            here += speed * (turn - at) * np.array([np.cos(heading), np.sin(heading)])
            at = turn
            heading += rng.choice([-1, 1]) * np.pi / 2
            turn += rng.uniform(1, 4)
        p[i] = here + speed * (t[i] - at) * np.array([np.cos(heading), np.sin(heading)])
    sigma = rng.uniform(*accuracy, n) * ACC2SIG
    u = noise(rng, n, 1.0, r ** interval)
    return p + error_scale * u * sigma[:, None], t, sigma


def found_pause(segments, first, end):
    """A Stop mostly inside the true pause [first, end) and sharing at least 2 locs with it."""
    return any(kind == 'S' and (shared := min(b, end) - max(a, first)) >= 2 and shared >= min(end - first, b - a) / 2
               for a, b, kind in segments)


def succeeds(case, params, seed):
    """Runs one seed of a case: 'still', 'short still', 'walk', 'a', 'block', 'b', 'd' or 'pause'."""
    if case == 'still':
        return [k for _, _, k in run_ml(*still(seed, **params))] == ['S']
    if case == 'short still':  # fewer locs than a Stop needs: one Move
        return [k for _, _, k in run_ml(*still(seed, **params))] == ['M']
    if case == 'walk':
        return all(k != 'S' for _, _, k in run_ml(*street_walk(seed, **params)))
    if case == 'a':
        return all(k != 'S' for _, _, k in run_ml(*straight_walk(seed, **params)))
    if case == 'block':
        return all(k != 'S' for _, _, k in run_ml(*city_block(seed, **params)))
    if case == 'pause':
        return found_pause(run_ml(*pause(seed, **params)), 10, 10 + params['pause_locs'])
    walk = 10 if case == 'b' else 6
    segments = run_ml(*stop_walk_stop(seed, walk, params['speed'], params['r']))
    if case == 'b':
        return ([k for _, _, k in segments] == ['S', 'M', 'S']
                and abs(segments[1][0] - 30) <= 1 and abs(segments[1][1] - (30 + walk)) <= 1)
    return any(k == 'M' and a < 30 + walk and b > 30 for a, b, k in segments)
