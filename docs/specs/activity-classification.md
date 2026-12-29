# Spec: Activity classification

**Status:** built (T41–T44) · **Tickets:** T41 (remove labels, [#122](https://github.com/BagelOrb/dude-park/issues/122)),
T42 (optional extra info of a loc, [#123](https://github.com/BagelOrb/dude-park/issues/123)), T43 (the classifier,
[#124](https://github.com/BagelOrb/dude-park/issues/124)), T44 (one look on the
Map and the Timeline, [#125](https://github.com/BagelOrb/dude-park/issues/125)).
The Timeline's lanes have since made way for an agenda ([#133](https://github.com/BagelOrb/dude-park/issues/133), [ui](../design/ui.md#timeline-featuretimeline)).

## Goal
Every tracked moment gets one of four **activity classes**: Vehicle, Bicycle, On foot or Still. The class comes from all the evidence
there is (speed, how far the locs lie apart, stops, Google's estimates) and is steady over time: *periods*, not a flicker of single
locs. It works without the user's help and without Google.

It replaces two things that made the screens messy: the class read from Google's estimate alone, with *Unknown* where that said nothing;
and the labels the user could assign, with everything that compared them with detection.

## Out of scope
- Telling a car from a bus or a train; vehicle identities.
- Learning the settings from data.
- Map matching (roads, railways): the app has no such data on the phone.
- New sensors, such as the step counter ([brainstorm](../product/brainstorm.md)).

## User stories
1. A dot and the line through it have the same colour, and the legend has one entry for it.
2. Where nothing was tracked there is no line.
3. I never see *Unknown* or *Unclassified*.
4. A train that waits at a station, or one wrong estimate on my bicycle, doesn't cut the ride in pieces.
5. My ride is a ride also when Google reported nothing.
6. I can tune everything the classification uses, and see for one loc what each piece of evidence says.
7. After the update my log, parking marks and pins are all still there, and files from older versions still open.

## Labels go (T41)
- Gone from the app: assigning, editing, showing and counting labels; the Timeline's *Labels* lane; the agreement card and its matrix;
  *Label and detection differ* on the map, in the legend, the filters, the Timeline and the jump buttons; and all code behind them. The
  settings `map.showLabels` and `map.showDisagreement` go too (a settings file that has them still loads: unknown keys are ignored).
- **Parking marks stay.** They are not labels: a moment and place, set from the action sheet of a loc. The sheet keeps *Parking mark*,
  *Zoom*, *Show in Timeline* and *Show on map*.
- **No data is deleted.** The table `labels` stays in the database, unread by the screens, so an update loses nothing. A restore still
  adds the labels of the backup that the table doesn't have (same start, end and class: already there), without mentioning them.
- **Files:** an export no longer has `labels`. The reader ignores them in an older file.

## Optional extra info of a loc (T42)
Database version 6 adds one nullable text column `extra` to `location_fix`: a JSON object with optional facts about the loc.

- Known key now: `speedAccuracy` (m/s, one σ; Android 8+), which tells the classifier how far to trust the speed.
- `null` for every loc of before, and for a loc without any extra. Nothing may require it: each reader has a rule for *absent*.
- Unknown keys, a wrong type and text that isn't JSON are treated as absent, never as an error. Backup and restore copy the text as it is,
  so an older app version loses nothing of a newer one's.
- Why not one column per fact: the next optional fact then needs no database version, no migration and no change for old backups.
- The export gets an optional key per known fact (`speedAccuracy`); files without it still open, and an older app ignores it.
- What the classifier makes of the log is **not** stored: it follows from the log and the settings, and would be outdated by both.

## The classifier (T43)
Pure Kotlin in `domain.classification`. It runs after the detection of stops and Moves, on the track it found, once for the Map, the
Timeline and the park pins.

```
locs ─► stops, Moves (as before) ─► units ─► evidence per unit ─► Viterbi ─► short periods absorbed ─► periods
                                      ▲              ▲
                            Google's estimates   speeds, distances
```

### 1. Units
The track in time order becomes a chain of **units**, points and pieces in turn:

- a **dot**: a single loc, at one moment;
- a **stop**: a stationary period, from its start to its end;
- a **piece**: the time between two successive points. With more than `detection.maxGapMinutes` between them it is **untracked**: it has no
  evidence and never gets a class, a line or a period. (A Lone loc can lie within the stop before it: the piece after it starts at the
  latest end so far and may be empty.)

### 2. Evidence per unit
Each unit gets a score per class: the sum of the logarithms of the likelihoods below, each times its weight. A unit without evidence
scores 0 for all, and takes its class from the units around it. This is the *estimate of the dot by itself*.

**Speed.** For class k the likelihood of speed v with error σ_v is

`L_k(v) = (1 − o) · [ s_k · H(v; √(σ_0² + σ_v²)) + (1 − s_k) · N(v; μ_k, √(σ_k² + σ_v²)) ] + o / v_max`

- μ_k and σ_k: the typical speed of the class and its spread. H is the half-normal density of standing still, with spread σ_0
  (`stillSpeedSpreadKmh`). s_k is the share of the time a class stands still: at lights, at stations. For Still it is 1.
- For Vehicle, v in N is at most μ_k: faster than typical is as likely as typical. A train at 160 km/h or an aeroplane is a vehicle, and
  would otherwise be nonsense for all four classes alike, so that a vague estimate decided. (L is then no longer a density that adds up to
  1; only the comparison between the classes matters.)
- o: the share of speeds that are nonsense, spread evenly up to v_max. It bounds what one bad speed can do.

Which speed:
| Unit | v | σ_v | Weight |
|------|---|-----|--------|
| dot | the loc's own speed; none: no evidence | `speedAccuracy`, else `defaultSpeedAccuracyKmh` | `speedWeightPercent` × w |
| piece | distance ÷ time over its *distance window* | √(σ_a² + σ_b²) ÷ time, from the accuracies of both ends of the window (`defaultAccuracyMeters` without one) | `distanceWeightPercent` × w |
| stop | 0 | 0 | `distanceWeightPercent` × w |

**The distance window** of a piece runs from the earliest to the latest point that lies within half of `distanceWindowMinutes` of the
piece's middle, and always holds the piece itself. It never crosses an untracked piece or a stop. With locs 10 s apart the step from one to the
next is mostly GPS noise; over two minutes it is movement.

**w, the evidence time.** Locs close together repeat each other's errors, so evidence counts per time, not per loc: w = duration ÷
`evidenceMinutes`. A distance is one measurement, so the pieces in a distance window share it: for a piece w = duration ÷ the length of its
window, if that is longer than `evidenceMinutes`. (Counting it in every piece made a distance weigh double at 20 s between locs.) The duration of a dot is half of each tracked piece beside it, at most `evidenceMinutes`. A dot with no tracked piece
beside it has w = 1. So a setting of 10 s between locs doesn't weigh six times as much as one of 60 s.

**Google's estimate.** Each class has one confidence, divided by the sum over the four classes: c_k (0 to 1). Google's *On foot* already
covers *Walking* and *Running*, so those two are added up only when *On foot* is missing. *Tilting* and *Unknown* say nothing; an estimate
with only those is no evidence, and neither is one with the same confidence in all four classes: Google often reports 10 for every type and
40 for *Unknown* when it has no idea. The log-likelihood is ln((c_k + f) / (1 + 4f)), with floor f
(`estimateFloorPercent`), so that a certain but wrong estimate costs a bounded amount. An estimate holds until the next one, but at most
`detection.estimateMaxAgeMinutes`. It counts in each stop and piece it overlaps, with weight `estimateWeightPercent` × overlap ÷
`evidenceMinutes`. A dot has no duration, so an estimate counts for it only when no tracked piece is beside it: then the estimate matched
to the loc, with w = 1.

### 3. The likeliest chain
A hidden Markov chain with the four classes as states. Between the middles of two successive units lies a time Δt (at least 1 s). With
D = `typicalPeriodMinutes`:

`P(j | k) = e^(−Δt/D) · [j = k] + (1 − e^(−Δt/D)) · Q(k, j)`

Q(k, k) is a quarter for every class, so that without evidence no class is likelier to last than another. The other three quarters are
even over the three other classes, except that Vehicle ↔ Bicycle directly is `directRideChangePercent` as likely as another change (one
walks between them), scaled to add up to 1. So an untracked hour makes any change free, a minute hardly.

The Viterbi path gives the class of each unit. Equal scores go to Still, then On foot, Bicycle, Vehicle: without evidence nothing moved.
Untracked pieces only pass time on.

### 4. Periods
Successive units of one class, with no untracked piece between, are one **activity period** `[start, end)`. A period shorter than
`minPeriodMinutes`, or of no length, with a neighbour on a tracked side is absorbed, the shortest first: it gets the class of the neighbour that explains
its evidence best. Then the neighbours are joined, until none is left. A period with no tracked neighbour stays, however short.

Each dot, stop and piece has the class of its period, so a dot and its line never differ within one. At a change of class the
piece belongs to the period its evidence fits.

### Settings
Group `classification`, all in `defaults.json`, on the Settings screen, and with *Reset* like the others. Nothing of the above is a
constant in code.

| Key (`classification.…`) | Default | Range |
|--------------------------|---------|-------|
| `stillSpeedSpreadKmh` | 1 | 0.1–10 |
| `onFootSpeedKmh` / `onFootSpeedSpreadKmh` | 4.8 / 2 | 1–15 / 0.5–10 |
| `bicycleSpeedKmh` / `bicycleSpeedSpreadKmh` | 16 / 6 | 5–45 / 1–20 |
| `vehicleSpeedKmh` / `vehicleSpeedSpreadKmh` | 45 / 28 | 10–200 / 5–100 |
| `onFootStandstillPercent` | 10 | 0–90 |
| `bicycleStandstillPercent` | 10 | 0–90 |
| `vehicleStandstillPercent` | 15 | 0–90 |
| `speedOutlierPercent` | 5 | 0.1–50 |
| `maxSpeedKmh` | 200 | 50–1000 |
| `defaultSpeedAccuracyKmh` | 2 | 0.1–30 |
| `defaultAccuracyMeters` | 50 | 5–1000 |
| `speedWeightPercent` | 100 | 0–500 |
| `distanceWeightPercent` | 100 | 0–500 |
| `estimateWeightPercent` | 150 | 0–500 |
| `estimateFloorPercent` | 5 | 0.1–50 |
| `evidenceMinutes` | 1 | 0.1–30 |
| `distanceWindowMinutes` | 2 | 0–30 |
| `typicalPeriodMinutes` | 20 | 1–240 |
| `directRideChangePercent` | 2 | 0.1–100 |
| `minPeriodMinutes` | 2 | 0–30 |

The defaults are reasoned from typical speeds and tested on made-up journeys (a throwaway Python model, 40 random seeds each), not fitted to a
recorded log. **Known limit:** without any estimate a car that crawls through a city at bicycle speed can be taken for a bicycle.

### Journeys it must get right
Each is a test on made-up locs with noise from a fixed seed, at 60 s between locs unless said otherwise, and with the default settings:

1. Walk, bicycle, walk, Still at work: four periods, each edge at most 2 minutes off. With Google's estimates, and without any.
2. A train ride with stops of 1 to 3 minutes, Google says Vehicle: one Vehicle period.
3. A drive with two minutes at a light, no estimates: one Vehicle period.
4. A drive, then parked for 30 minutes, then a drive: three periods.
5. A bicycle ride with two single estimates that say Vehicle: one Bicycle period.
6. Eight hours at home with jitter and some estimates that say *Tilting* or *Unknown*: one Still period.
7. A log with no speeds and no estimates at 90 km/h: Vehicle.
8. Two walks with an untracked hour between them: two periods, and nothing over the hour.
9. One loc alone, with nothing else: Still.
10. A stroll at 3 km/h, no estimates: On foot.
11. Journey 1 with 10 s between locs gives the same periods, each edge at most 2 minutes off.
12. A train at 120 to 300 km/h, 20 s between locs, while Google has no idea or says nothing: one Vehicle period.
13. The same at 160 km/h while Google is sure of On foot, as when walking through the train: one Vehicle period.
14. A drive of 8 minutes at 20 km/h and then 8 at 35, 20 s between locs without speeds, Google only knows from minute 10: one Vehicle period.
15. A bicycle ride straight into a drive, no speeds and no estimates, at 20 s and 60 s between locs: two periods.

### What follows from it
- `ActivityClass` has no Unknown any more: Google's types *Tilting* and *Unknown* have no class (null), and an untracked piece neither.
- `AnalysedTrack.periods` replaces `spans`. The day summary and the cursor read it.
- **Park pins** ([spec](park-pins.md)) read the same classes, so a ride without estimates leaves a pin too. The keeper skips a look when the
  locs span less than half of `pins.minTripMeters` from the first one, as no trip can be in them; it no longer needs an estimate for that.
- The loc inspector shows the evidence of a loc by itself, unweighted (w = 1, weights 100 %, as weighted shares of locs 10 s apart look
  flat): the share per class (likelihoods → softmax) of its speed, of the way to and from it (the mean of the
  log-likelihoods of the pieces beside it, and of standing at a stop: the chain scores each piece by itself and never adds two), and of Google's
  estimate, and then the period it is in.

## One look (T44)
- **Map:** a line piece has the colour of its period, always solid; an untracked piece is not drawn, not even dashed. The dot of a stop has
  the colour of its period too.
- **Legend:** one row per class, with one sample that is a dot on its line. No rows for line styles.
- **Timeline:** the *Detected* lane draws the periods as bands in the class colour, with the stops and locs on them in the colour of the
  period they are in. The *Activity* lane shows Google's estimates as bars of the four classes, scaled to the four; an estimate that says
  nothing about them has no bar.
- **Texts:** Google's types *Tilting* and *Unknown* are left out wherever an estimate is written; when nothing is left the line isn't there.
- **Colours** (light / dark; the first three are validated for colour-vision deficiency, Still is a recessive neutral):
  Vehicle blue `#257de0` / `#338ced`, On foot orange `#f47230` / `#e76624`, Bicycle aqua `#00b894` / `#00a888`, Still grey `#8a8a8a` /
  `#9c9c9c`. Not every hue reaches 3:1 against the basemap, so a dot keeps its outline and the cards and the legend name the class.

## Done when
- The journeys above pass, and no text, legend or colour for Unknown, a label or a disagreement is left in the app.
- A database of each older version migrates to 6 with all its rows, the labels included.
- This spec replaces the specs *Labels and dashboard* and *Activity colours and Timeline*, which are deleted; what still holds of them is
  here or in [ui](../design/ui.md).
