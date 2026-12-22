"""Prints the success rates that docs/specs/track-segmentation.md quotes (takes some minutes).

200 seeds per case, 400 for the short still blocks, the walks and the city block.
Usage: python3 scripts/segmentation/rates.py [seeds]   (a number overrides both, for a quick run)
       python3 scripts/segmentation/rates.py --walks SEEDS
           the walks with one loc every 60 s only
       python3 scripts/segmentation/rates.py --reach MINUTES
           the cases the spec quotes for other values of detection.positionReachMinutes (200 seeds)
       python3 scripts/segmentation/rates.py --interval SECONDS
           the walks with one loc every SECONDS instead of every 60 s (400 seeds)
"""
import sys
from multiprocessing import Pool

import numpy as np

import seg
from seg import ACC2SIG, run_ml
from sim import NORMAL, STROLL, succeeds

# Accuracy per loc in metres, and how much larger the real error is than the reported accuracy says.
WALK_NOISE = [((5, 25), 1.0, '5-25 m'), ((15, 40), 1.0, '15-40 m'), ((5, 25), 1.5, '5-25 m, error 1.5x')]


def walk_cases(interval=1.0):
    return [(f'walk, {v} m/min, {label}, AR {r}', 'walk',
             dict(speed=v, r=r, accuracy=accuracy, error_scale=scale, interval=interval), 400)
            for accuracy, scale, label in WALK_NOISE for v in (STROLL, NORMAL) for r in (0, .82)]


CASES = (
    [(f'still, {n} locs, AR {r}', 'still', dict(n=n, r=r), 400) for n in (5, 6, 8, 12) for r in (0, .82)]
    + [(f'short still, {n} locs, AR {r}', 'short still', dict(n=n, r=r), 400) for n in (3, 4) for r in (0, .82)]
    + [(f'still, {n} locs, AR {r}', 'still', dict(n=n, r=r), 200) for n in (60, 200) for r in (0, .5, .7, .82, .9)]
    + walk_cases()
    + [(f'city block, AR {r}', 'block', dict(r=r), 400) for r in (0, .82)]
    + [(f'(a) straight walk, {v} m/min', 'a', dict(speed=v), 200) for v in (STROLL, NORMAL)]
    + [(f'({c}) {v} m/min, AR {r}', c, dict(speed=v, r=r), 200)
       for c in ('b', 'd') for v in (STROLL, NORMAL) for r in (0, .82)]
    + [(f'{k}-loc pause, {v} m/min, AR {r}', 'pause', dict(pause_locs=k, speed=v, r=r), 200)
       for k in (5, 10) for v in (STROLL, NORMAL) for r in (0, .82)]
)


REACH_CASES = [
    ('still, 12 locs, AR 0.82', 'still', dict(n=12, r=.82)),
    ('still, 200 locs, AR 0.9', 'still', dict(n=200, r=.9)),
    ('city block, AR 0', 'block', dict(r=0)),
    ('5-loc pause, 40 m/min, AR 0.82', 'pause', dict(pause_locs=5, speed=STROLL, r=.82)),
]


def _set_reach(minutes):
    seg.REACH_MINUTES = minutes


def _run(job):
    return succeeds(*job)


def fixtures():
    """Noise-free stroll and still phone, and the slowest noise-free speed (steps of 0.25 m/min) that gives a Move."""
    print('\n| Noise-free | Stroll | Still | First Move at |\n|---|---|---|---|')
    for acc in (5, 15, 40):
        for n in (10, 20):
            t = np.arange(n) * 1.0
            sig = np.full(n, acc * ACC2SIG)

            def kinds(speed):
                return ''.join(k for *_, k in run_ml(np.c_[speed * t, 0 * t], t, sig))

            first = next(v / 4 for v in range(1, 1000) if 'M' in kinds(v / 4))
            print(f'| {n} locs, +-{acc} m | {kinds(STROLL)} | {kinds(0)} | {first} m/min |')


if __name__ == '__main__':
    if sys.argv[1:2] == ['--reach']:
        with Pool(initializer=_set_reach, initargs=(float(sys.argv[2]),)) as pool:
            for name, case, params in REACH_CASES:
                results = pool.map(_run, [(case, params, seed) for seed in range(200)], chunksize=5)
                print(f'| {name} | {100 * sum(results) / 200:.1f} % |', flush=True)
        sys.exit()
    if sys.argv[1:2] in (['--walks'], ['--interval']):
        walks = sys.argv[1] == '--walks'
        interval = 1.0 if walks else float(sys.argv[2]) / 60
        with Pool() as pool:
            for name, case, params, seeds in walk_cases(interval):
                seeds = int(sys.argv[2]) if walks else seeds
                results = pool.map(_run, [(case, params, seed) for seed in range(seeds)], chunksize=5)
                print(f'| {name} | {100 * sum(results) / seeds:.1f} % |', flush=True)
        sys.exit()
    override = int(sys.argv[1]) if len(sys.argv) > 1 else None
    with Pool() as pool:
        print('| Case | Success |\n|---|---|')
        for name, case, params, seeds in CASES:
            seeds = override or seeds
            results = pool.map(_run, [(case, params, seed) for seed in range(seeds)], chunksize=5)
            print(f'| {name} | {100 * sum(results) / seeds:.1f} % |', flush=True)
    fixtures()
