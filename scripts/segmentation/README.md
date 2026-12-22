# Segmentation reference

A Python reference for the [T18 spec](../../docs/specs/track-segmentation.md).
It is not app code: the app's port is in `domain.detection`. It needs Python 3 and numpy, and no network.

- `python3 scripts/segmentation/rates.py`: the success rates the spec quotes
  (200 or 400 seeds; a few minutes). A number of seeds may be given for a quick
  run; `--reach MINUTES` prints the cases quoted for other values of
  `detection.positionReachMinutes`, `--walks SEEDS` only the walks at 60 s
  with that many seeds (4 000 take about 2 minutes on 4 cores), `--interval SECONDS` the walks with
  another loc interval than 60 s.
- `python3 scripts/segmentation/day.py [days]`: the full-day simulation, 1440
  locs in one block (default 100 days, about 7 minutes on 4 cores).
- `python3 scripts/segmentation/bridge.py [track.csv [hide_limit_metres]]`:
  segmentation and T12 bridging of one track, for test expectations. For cases
  with activity estimates, import `pipeline()` and pass `estimates` as
  (minute, activity type, confidence).
- `python3 scripts/segmentation/fixtures.py`: writes the blocks and
  `seg.py`'s decisions (`app/src/test/resources/segmentation/posterior-reference.txt`)
  that the Kotlin tests must reproduce. Run it after a change of the criterion.
- `seg.py` (the segment costs, the posterior over segmentations and the
  dynamic programs) and `sim.py` (the simulated
  cases) are imported by the scripts above.
