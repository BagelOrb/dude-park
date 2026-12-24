# Test journeys

Whole days of which the truth is known, run through the real detection, classification and park pins with the settings the app ships
with. They show how well the app does, also where it does badly. Code: `app/src/test/java/com/bagelorb/dudepark/scenario/`.

## Made-up days
- `TrueDay` says second by second what really happens: legs with a cruising speed, acceleration and halts.
- `Phone` records it, with the faults of real phones: errors that last, coarse network locs indoors, no locs in a tunnel, locs without
  a speed, a loc that is kilometres off but claims to be accurate; and a `Google` that is right, vague, late, wrong or silent.
- `Scenarios` lists the days, each with the least the app must reach.
- `ScenarioTest` runs each ten times with fixed seeds and fails when one gets worse, or when less of the day gets a class. **The minimums say what the app does now, not what it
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
GPS tracks from 2007–2012, mostly in Beijing, of which 69 people wrote down how they travelled: on foot, by bus, by car and so on.
Its licence allows any non-commercial use but no passing on, also of what is made from them: **never commit them**, put them or their
report in a PR, or let CI upload or cache them.

**In CI** the job `real-tracks` downloads them from Microsoft on every PR, scores 841 days, and fails when a way of travelling, the park
pins or the covered time gets worse than the minimums in `RealTracksTest`. The table is in the summary of the run. If only the download
fails, run the job again.

**Locally**, or in an agent session (the network must allow `download.microsoft.com`):
```
scripts/geolife.py
./gradlew testDebugUnitTest --rerun --tests '*RealTracksTest'
```
The first downloads 300 MB once, to `~/.cache/dude-park-geolife/`, and writes the days to `app/build/real-tracks/`. The second writes
`scores.md` there, and `report.html` with the 60 worst days.

What is real and what isn't: the locs, their times and the way of travelling are real. GeoLife has no accuracy (a guess of 15 m), no speed
(worked out from the neighbouring locs) and no estimates of Google; those are made up: often without an idea, but never
wrong, so the scores with them are probably a little too good. Each day is also scored without them. Stretches of more than 5 minutes
without a loc are left out of the truth. The labels are rough at the edges, and a rest during a walk is labelled as walking, so *Still* always counts as wrong.

Result (December 2026):

| Really | Hours | Right | Right without Google | Most often taken for |
|---|--:|--:|--:|---|
| walk | 369.5 | 89.5 % | 62.0 % | still |
| bus | 283.5 | 85.7 % | 34.0 % | on foot |
| car | 209.5 | 95.8 % | 77.0 % | on foot |
| bike | 171.2 | 90.6 % | 74.2 % | on foot |
| train | 122.0 | 98.7 % | 94.7 % | – |
| subway | 60.0 | 76.0 % | 64.9 % | on foot |
| taxi | 46.8 | 89.6 % | 66.0 % | on foot |
| airplane | 6.4 | 92.4 % | 87.2 % | bicycle |
| boat | 1.6 | 20.4 % | 0.0 % | still |

Of the cars left behind 12 of 16 have a pin within 150 m, of the bicycles 9 of 11.

## Don't overfit
A better score is not the goal; a better app is. So when tuning on these days:
- change few settings, to round values, each with a reason that would hold without the data;
- choose on half of the people (the first three digits of a file's name are the person) and check on the others;
- look at the scores without Google first: the made-up Google is never wrong, so trusting it more always scores better;
- remember that Beijing has slow bicycles and slow traffic: `racing-bicycle`, `fast-bicycle` and `ParkPinKeeperTest` guard the other side.

Some mistakes can't be fixed from the recording alone: a bus is no different from one's own car, and a car in a jam moves like a bicycle.
