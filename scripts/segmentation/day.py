"""Whole days of 1-min locs in one block (+-15 m): four long stops, and six pauses, two each of 3, 5 and 10 locs in random order.

A day: a long stop of 240 locs; then for each pause a walk of 8-19 locs, the pause and another walk of 8-19 locs, with a long stop of
150 locs after the second pause and of 120 after the fourth; the rest of the 1440 locs is a last long stop. A walk turns every 5 locs.

Usage: python3 scripts/segmentation/day.py [days]   (default 100, as the spec quotes; about 7 minutes on 4 cores)
"""
import sys
from multiprocessing import Pool

import numpy as np

from seg import ACC2SIG, run_ml
from sim import NORMAL, STROLL, found_pause, noise


def day(seed, speed, r):
    """Returns (x, t, sig, truth): 1440 locs, truth a list of (kind, first, end)."""
    rng = np.random.default_rng(seed)
    p = [np.zeros(2)]
    truth = []
    heading = 0.0

    def stay(n, kind):
        first = len(p)
        p.extend([p[-1].copy() for _ in range(n)])
        truth.append((kind, first, len(p)))

    def walk(n):
        nonlocal heading
        first = len(p)
        heading = rng.uniform(0, 2 * np.pi)
        for i in range(n):
            if i and i % 5 == 0:
                heading += rng.choice([-1, 1]) * np.pi / 2
            p.append(p[-1] + speed * np.array([np.cos(heading), np.sin(heading)]))
        truth.append(('walk', first, len(p)))

    pauses = list(rng.permutation([3, 3, 5, 5, 10, 10]))
    stay(240, 'long')
    for i, k in enumerate(pauses):
        walk(int(rng.integers(8, 20)))
        stay(int(k), f'pause{k}')
        walk(int(rng.integers(8, 20)))
        if i in (1, 3):
            stay(150 if i == 1 else 120, 'long')
    stay(1440 - len(p), 'long')
    x = np.array(p)
    n = len(x)
    sig = np.full(n, 15 * ACC2SIG)
    return x + noise(rng, n, 1.0, r) * sig[:, None], np.arange(n) * 1.0, sig, truth


def score(job):
    speed, r, seed = job
    x, t, sig, truth = day(seed, speed, r)
    segments = run_ml(x, t, sig)
    result = {}
    for kind, a, b in truth:
        if kind.startswith('pause'):
            result.setdefault(kind, []).append(found_pause(segments, a, b))
        elif kind == 'long':  # one Stop covers at least 95 % of it, and no other Stop lies inside
            inside = [(s0, s1) for s0, s1, c in segments if c == 'S' and min(s1, b) - max(s0, a) > (s1 - s0) / 2]
            result.setdefault('long stop: one Stop', []).append(
                len(inside) == 1 and min(inside[0][1], b) - max(inside[0][0], a) >= .95 * (b - a))
        else:  # a walk has no Stop mostly inside it; stricter: none of its locs is in a Stop, but for the last, which is
            # where the next stay is
            result.setdefault('walk: no Stop inside', []).append(
                not any(c == 'S' and min(s1, b) - max(s0, a) > (s1 - s0) / 2 for s0, s1, c in segments))
            result.setdefault('walk: no loc in a Stop', []).append(
                not any(c == 'S' and min(s1, b - 1) > max(s0, a) for s0, s1, c in segments))
    return result


if __name__ == '__main__':
    days = int(sys.argv[1]) if len(sys.argv) > 1 else 100
    with Pool() as pool:
        for speed in (STROLL, NORMAL):
            for r in (0, .82):
                total = {}
                for result in pool.map(score, [(speed, r, seed) for seed in range(days)]):
                    for key, values in result.items():
                        total.setdefault(key, []).extend(values)
                print(f'{speed} m/min, AR {r}: '
                      + ', '.join(f'{k} {100 * np.mean(v):.1f} % ({sum(v)}/{len(v)})' for k, v in sorted(total.items())), flush=True)
