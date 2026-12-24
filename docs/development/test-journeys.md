# Test journeys

Whole days of which the truth is known, run through the real detection, classification and park pins with the settings the app ships
with. They show how well the app does, also where it does badly. Code: `app/src/test/java/com/bagelorb/dudepark/scenario/`.

## Made-up days
- `TrueDay` says second by second what really happens: legs with a cruising speed, acceleration and halts.
- `Phone` records it, with the faults of real phones: errors that last, coarse network locs indoors, no locs in a tunnel, locs without
  a speed, a loc that is kilometres off but claims to be accurate; and a `Google` that is right, vague, late, wrong or silent.
- `Scenarios` lists the days, each with the least the app must reach.
- `ScenarioTest` runs each ten times with fixed seeds and fails when one gets worse. **The minimums say what the app does now, not what it
  should do**: a low one is a known weakness. An improvement tightens them.

A new day is one entry in `Scenarios`. Never copy a real log of a user into the repo: rebuild what was odd about it.

```
./gradlew testDebugUnitTest --rerun --tests '*Scenario*'
```
The scores are in `app/build/test-results/testDebugUnitTest/TEST-*ScenarioTest.xml`. The run also writes to `app/build/scenarios/`:
- `report.html`: per day the truth beside what the app makes of it, on a map and in time;
- one `.json` per day: an [export file](../design/export-format.md) to open in the app (Account › Data › **Open export…**). The key `truth`
  in it is ours; the app ignores it. The days lie around 52° N 5° E and don't follow roads.

## Real tracks
[GeoLife](https://www.microsoft.com/en-us/research/publication/geolife-gps-trajectory-dataset-user-guide/) (Microsoft Research) holds
GPS tracks from 2007–2012, mostly in Beijing, of which 69 people wrote down how they travelled.
Its licence allows any non-commercial use but no passing on, also of what is made from them: **never commit them**, or put them or their report in a PR.

1. Download [the zip](https://download.microsoft.com/download/F/4/8/F4894AA5-FDBC-481E-9285-D5F8C4C4F039/Geolife%20Trajectories%201.3.zip)
   (300 MB) to a folder outside the repo.
2. `scripts/geolife.py <the zip>` writes 275 days to `app/build/real-tracks/`, a loc every 20 s (`--files`, `--seconds`, `--no-speeds`).
3. The same Gradle command scores them and writes `app/build/real-tracks/report.html` with the 60 worst days.

What to keep in mind: GeoLife has no accuracy (a guess of 15 m), no speed (worked out from the neighbouring locs) and no Google estimates;
its labels are rough at the edges, and a rest during a walk is labelled as walking, so *Still* always counts as wrong.

First result (December 2026, 275 days, 373 hours, no estimates):

| Really | Vehicle | Bicycle | On foot | Still |
|--------|---------|---------|---------|-------|
| Vehicle (198 h) | **49 %** | 29 % | 14 % | 8 % |
| Bicycle (71 h) | 1 % | **68 %** | 19 % | 11 % |
| On foot (105 h) | 1 % | 3 % | **61 %** | 34 % |

City traffic is slower than the settings assume: over two minutes the vehicles do 22 km/h in the middle case, and the bicycles 11 km/h.
