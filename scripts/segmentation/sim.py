"""Seeded case generators and success criteria of the required simulation tests (docs/specs/track-segmentation.md).

1 loc/min; each case returns (x, t, sig): metres (n,2), minutes (n,), sigma per axis in metres (n,).
"""
import numpy as np

from seg import ACC2SIG, MIN_LOCS, run_ml


def noise(rng, n, sigma, r):
    """AR(1) noise per axis with correlation r between successive locs."""
    e = np.zeros((n, 2))
    e[0] = rng.normal(size=2) * sigma
    for i in range(1, n):
        e[i] = r * e[i - 1] + np.sqrt(1 - r * r) * sigma * rng.normal(size=2)
    return e


def still(seed, n, r):
    rng = np.random.default_rng(seed)
    sigma = 15 * ACC2SIG
    return np.array([100., 50.]) + noise(rng, n, sigma, r), np.arange(n) * 1.0, np.full(n, sigma)


def straight_walk(seed, n=20):
    """Case (a): 50 m/min at +-40 m, independent noise."""
    rng = np.random.default_rng(seed)
    sigma = 40 * ACC2SIG
    t = np.arange(n) * 1.0
    return np.c_[50 * t, 0 * t] + noise(rng, n, sigma, 0.0), t, np.full(n, sigma)


def stop_walk_stop(seed, walk_locs, speed, r):
    """Cases (b) and (d): 30 locs still, the walk, 30 locs still, at +-15 m."""
    rng = np.random.default_rng(seed)
    sigma = 15 * ACC2SIG
    n = 30 + walk_locs + 30
    p = np.zeros((n, 2))
    p[30:30 + walk_locs, 0] = speed * (np.arange(walk_locs) + 1)
    p[30 + walk_locs:, 0] = speed * (walk_locs + 1)
    return p + noise(rng, n, sigma, r), np.arange(n) * 1.0, np.full(n, sigma)


def city_block(seed, r):
    rng = np.random.default_rng(seed)
    n = int(rng.integers(20, 31))
    turns = int(rng.integers(4, 7))
    while True:
        turn_at = np.sort(rng.choice(np.arange(3, n - 2), turns, replace=False))
        if np.all(np.diff(turn_at) >= 2):
            break
    speed = rng.uniform(50, 80)
    heading = rng.uniform(0, 2 * np.pi)
    p = np.zeros((n, 2))
    sigma = rng.uniform(15, 40, n) * ACC2SIG
    for i in range(1, n):
        if i in turn_at:
            heading += rng.choice([-1, 1]) * np.pi / 2
        p[i] = p[i - 1] + speed * np.array([np.cos(heading), np.sin(heading)])
    u = noise(rng, n, 1.0, r)  # standardised error, then scaled per loc
    return p + u * sigma[:, None], np.arange(n) * 1.0, sigma


def succeeds(case, params, seed, min_stop=MIN_LOCS):
    """Runs one seed of a case: 'still', 'a', 'block', 'b' or 'd'."""
    if case == 'still':
        segments = run_ml(*still(seed, **params), min_stop)
        return [k for _, _, k in segments] == ['S']
    if case == 'a':
        return all(k != 'S' for _, _, k in run_ml(*straight_walk(seed), min_stop))
    if case == 'block':
        return all(k != 'S' for _, _, k in run_ml(*city_block(seed, **params), min_stop))
    walk = 10 if case == 'b' else 6
    speed = 60 if case == 'b' else 50
    segments = run_ml(*stop_walk_stop(seed, walk, speed, params['r']), min_stop)
    if case == 'b':
        return ([k for _, _, k in segments] == ['S', 'M', 'S']
                and abs(segments[1][0] - 30) <= 1 and abs(segments[1][1] - (30 + walk)) <= 1)
    return any(k == 'M' and a < 30 + walk and b > 30 for a, b, k in segments)
