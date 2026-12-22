"""Writes app/src/test/resources/segmentation/posterior-reference.txt: inputs and seg.py's decisions, which the Kotlin tests must reproduce.

One block per line: `east,north,minutes,sigma;...` `|` rho `|` z (-2 ln of the block's marginal likelihood at rho) `|` P(Stop)
of each loc, comma-separated `|` segments as `first-end-S` or `first-end-M`.
Usage: python3 scripts/segmentation/fixtures.py
"""
from pathlib import Path

import numpy as np

from seg import ACC2SIG, fit

OUT = Path(__file__).resolve().parents[2] / 'app/src/test/resources/segmentation/posterior-reference.txt'


def block(seed):
    """Stays and walks, with irregular intervals and mixed accuracy; every seventh block is longer."""
    rng = np.random.default_rng(seed)
    m = int(rng.integers(30, 70)) if seed % 7 == 0 else int(rng.integers(3, 16))
    t = np.cumsum(rng.choice([0.25, 0.5, 1, 1, 1, 1, 2, 4.5], m))
    sig = rng.choice([5, 15, 40], m) * ACC2SIG if seed % 3 else rng.uniform(3, 60, m) * ACC2SIG
    p = np.zeros((m, 2))
    speed, heading = 0.0, 0.0
    for i in range(1, m):
        if rng.random() < 0.15:
            speed, heading = float(rng.choice([0, 0, 2, 40, 80, 400])), rng.uniform(0, 2 * np.pi)
        p[i] = p[i - 1] + speed * (t[i] - t[i - 1]) * np.array([np.cos(heading), np.sin(heading)])
    noise = rng.choice([0.0, 0.3, 1.0, 2.0])
    return p + noise * rng.normal(size=(m, 2)) * sig[:, None], t, sig


if __name__ == '__main__':
    lines = []
    for seed in range(300):
        x, t, sig = block(seed)
        segments, r, z, p_stop = fit(x, t, sig)
        locs = ';'.join(f'{float(a)!r},{float(b)!r},{float(c)!r},{float(d)!r}' for (a, b), c, d in zip(x, t, sig))
        probabilities = ','.join(f'{float(p)!r}' for p in p_stop)
        lines.append(f'{locs}|{r}|{float(z)!r}|{probabilities}|' + ' '.join(f'{a}-{b}-{k}' for a, b, k in segments))
    OUT.write_text('\n'.join(lines) + '\n')
    kinds = [k for line in lines for k in line.rsplit('|', 1)[1].split()]
    print(len(lines), 'blocks,', sum(k.endswith('S') for k in kinds), 'stops,', sum(k.endswith('M') for k in kinds), 'moves')
