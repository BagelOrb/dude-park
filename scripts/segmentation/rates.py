"""Prints the success rates that docs/specs/track-segmentation.md quotes (200 seeds per case; takes some minutes).

Usage: python3 scripts/segmentation/rates.py [seeds]
"""
import sys
from multiprocessing import Pool

from sim import succeeds

CASES = (
    [(f'still, {n} locs, AR {r}', 'still', dict(n=n, r=r)) for n in (200, 60) for r in (0, .5, .7, .82, .9)]
    + [(f'city block, AR {r}', 'block', dict(r=r)) for r in (0, .82)]
    + [('(a) straight walk', 'a', {})]
    + [(f'({c}) AR {r}', c, dict(r=r)) for c in ('b', 'd') for r in (0, .82)]
)


def _run(job):
    return succeeds(*job)


def rate(pool, case, params, seeds, min_stop):
    jobs = [(case, params, seed, min_stop) for seed in range(seeds)]
    return 100 * sum(pool.map(_run, jobs, chunksize=10)) / seeds


if __name__ == '__main__':
    seeds = int(sys.argv[1]) if len(sys.argv) > 1 else 200
    with Pool() as pool:
        print('| Case | Success, min 3 locs |\n|---|---|')
        for name, case, params in CASES:
            print(f'| {name} | {rate(pool, case, params, seeds, 3):.1f} % |', flush=True)
        print('\n| Case | Success, Stop min 2 locs |\n|---|---|')
        for r in (0, .82):
            print(f'| city block, AR {r} | {rate(pool, "block", dict(r=r), seeds, 2):.1f} % |', flush=True)
