# Spec: Statistical track segmentation

**Status:** T18 built (see [Built (T18)](#built-t18)); T19 postponed by the owner · **Tickets:** T18 [#41](https://github.com/BagelOrb/dude-park/issues/41), T19 [#42](https://github.com/BagelOrb/dude-park/issues/42)

## Goal
Find the most likely explanation of the GPS track as a sequence of **stops**
and **movement**, with no tuned penalty: the only free constants are physical
(walking speed and how far a position may reach).

The current merge grows a stop greedily, one loc at a time. A slow walk whose
locs are close together compared with their accuracy (for example 50 m/min
at ±40 m) therefore becomes a chain of small stops. This spec replaces the
greedy *joining* step with an optimal segmentation that compares a stop model
against a movement model.

T19 then hides short pauses inside one kind of transport, such as a traffic
light in a car, so they are not taken for parking.

[T12](still-period-gaps.md) is built first:
- the period σ with n_eff;
- bridging stops at one spot across gaps.

T18 changes how the first stops are found, and T12's n_eff (see
[Effective sample size](#effective-sample-size)). Bridging then runs on those
stops.

## Out of scope
- Curved-motion models (splines, Kalman smoothing).
- Speed limits per transport type.
- Using raw accelerometer data.
- Parking-candidate logic (the future default and candidates modes). It uses
  these segments later.

## Model (T18)
A Python reference of this model is in
[`scripts/segmentation/`](../../scripts/segmentation/README.md): the criterion
in `seg.py`, the whole pipeline with bridging in `bridge.py`.

- **Which locs are fitted:** in this order:
  - *Hidden* locs are those *Hide inaccurate locs* hides (accuracy none, ≤ 0
    or above `detection.accuracyLimitMeters`; none when it is off). They are
    not segmented and not shown; T12's bridging still uses them as evidence.
  - The other (*shown*) locs are sorted by time, keeping the input order of
    locs with the same time.
  - A shown loc is *fitted* when its accuracy is usable (above 0 and at most
    `detection.maxJoinAccuracyMeters`) and its time differs from that of the
    previous fitted loc. So of two usable locs with the same time, the first is
    fitted (Δt = 0 would give ρ_i = 1 and divide by zero). Every other shown
    loc is `Lone`.
- **Blocks:** the fitted locs are cut into blocks wherever two successive
  fitted locs are more than `detection.maxGapMinutes` apart, so hidden and
  `Lone` locs don't fill a gap. No segment spans such a gap, and T12's
  bridging handles gaps between stops. Each block is fitted on its own: m, ρ,
  Δt_i, Δt_med, loc 0, the first loc and the mean time below are all over the
  block's fitted locs. A `Lone` loc does not split a segment or a block.
- **Coordinates:** east and north in metres from the block's first fitted loc,
  using an equirectangular projection (exact enough over a few km).
- **Model:** each axis is x_i = μ(t_i) + e_i.
  - μ is constant on a **Stop** segment (k = 2 parameters for the two axes)
    and linear in time on a **Move** segment (k = 4).
  - e is heteroscedastic AR(1): σ_i = accuracy_i / 1.510 (T11), and the
    correlation with the previous fitted loc is ρ_i = ρ^(Δt_i / Δt_med),
    where Δt_i is the time since that loc and Δt_med the median of those
    intervals.
- **Whitening**, applied to the whole block, across segment boundaries:
  - y_i = (x_i/σ_i − ρ_i x_{i−1}/σ_{i−1}) / √(1 − ρ_i²);
  - the regressor rows (1, t_i) are transformed the same way, into
    (r0_i, r1_i);
  - loc 0 is not whitened: y_0 = x_0/σ_0 and (r0_0, r1_0) = (1, t_0)/σ_0.

  So the first loc of a segment is whitened against the loc before it, with
  the regressors of its own segment at both times. That uses the segment's own
  μ for the previous loc, an approximation at segment boundaries (chosen so
  that segment costs stay independent), so the likelihood is not exact there.
  Time is in minutes, centred on the mean time of the block's fitted locs, as
  doubles (squared epoch times would lose precision).
- **Criterion:** ρ and the segmentation are chosen jointly, as the pair with
  the lowest

  **C = 2 Σ_{i≥1} ln(1 − ρ_i²) + Σ_segments c**

  where c comes from the prefix sums Q00 = Σ r0², Q01 = Σ r0 r1,
  Q11 = Σ r1², U0 = Σ r0 y, U1 = Σ r1 y (U0 and U1 are east–north vectors)
  and YY = Σ |y|² over the segment's locs:
  - **Stop:** c = YY − |U0|²/Q00 + 2 ln(1 + σ_p² Q00) + 2 ln 2
  - **Move:** c = c_Stop − |U1 − (Q01/Q00) U0|² / (S + 1/V²)
    + 2 ln(1 + V² S), with S = max(Q11 − Q01²/Q00, 0) and c_Stop of the same
    locs.

  The first term of C is the log-determinant of the whitening, over both axes.
- **Physical constants:**
  - **V** = `detection.walkingSpeedMetersPerMinute`, default 80 (normal
    walking, about 5 km/h).
  - **σ_p** = V × `detection.positionReachMinutes`, default 30 (range
    10–120): how far you can plausibly be from where a segment's position prior
    is centred, expressed as minutes of walking. It is its own setting, so the
    bridge gap does not affect the segmentation.

  The slowest pace that still counts as walking (a stroll, Dutch *slenteren*)
  is about 2.5 km/h = 40 m/min. It is used in the tests, not in the model.
- **Minimum segment length:** 3 locs, for Stop and Move alike. It is a design
  choice: 2 locs fit a velocity exactly, so 3 is the shortest run that can
  speak against a Move, and both segment types are treated the same. Other
  minima were not simulated with this criterion. A block with fewer than 3
  fitted locs has no segment; its locs are `Lone`.
- **Segmentation:** an exact O(m²) dynamic program per ρ.
  - F(j) = min over i of F(i−1) + min(c_Stop(i..j), c_Move(i..j)), with
    j − i + 1 ≥ 3. A segment's cost is O(1) and depends on no other segment.
  - On a tie, Stop beats Move, the earlier start beats the later one, and the
    smaller ρ beats the larger.
- **ρ grid:** 14 values: 0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.65, 0.7, 0.75,
  0.8, 0.85, 0.9, 0.93. The grid is numerical resolution, not a tuned penalty
  (it is not a setting).
- **No α.** The segmentation has no significance level.
  `detection.significancePercent` keeps its role in bridging and outlier
  tests (T12) only.

### Where the criterion comes from
C is −2 ln of the posterior of the segmentation, its segment types and ρ, up
to a constant: the priors below times the marginal likelihood of the whitened
block. ρ is not integrated out; the best grid value is taken.
- A segment's whitened rows are y = r0 a + r1 v + noise, per axis, with unit
  normal noise, a the position and v the velocity (v = 0 for a Stop).
- **Position:** a has a broad Gaussian prior with sd σ_p. Integrating it out,
  in the broad-prior form (σ_p² Q00 ≫ 1, the prior's mean drops out), gives
  YY − |U0|²/Q00 + 2 ln(1 + σ_p² Q00) over the two axes.
- **Velocity** of a Move: v has the prior N(0, V² I). Integrating it out too
  gives the two further terms of c_Move, where S is what is left of the time
  regressor after the position is fitted.
- **Priors on the segmentation:** all segmentations are equally likely, and a
  segment is as likely a Stop as a Move (the 2 ln 2).

The integrals are exact; the two approximations are the broad-prior form and
the previous loc's residual at segment boundaries (above).

It replaces BIC ((k + 1) ln m per segment), whose penalty is only right for
many locs: BIC often failed to call a short still block one Stop.

### Why σ_p = V × the position reach
30 minutes was chosen after comparing priors in a design study (the rejected
ones are not in the scripts):
- V × the segment's own duration did worse on city-block walks.
- V × 5 min did worse on city-block walks too.
- A Markov prior (from the previous loc) split long still phones.
- V × the block's duration makes the result depend on unrelated history.

The chosen prior has a cost: pauses are found less often inside a full day
than alone. A 5-loc pause at 40 m/min with AR 0.82 noise is found in 87 % of
cases alone and 72 % inside a day.

### Known limits
Full-day figures are from `day.py` (100 days); the others from `rates.py`.
- **A stroll with correlated noise in a day-long block:** at 40 m/min with
  AR 0.82, 53 % of the walks in the full-day simulation contain a false Stop
  (3 % at 80 m/min).
- **A 3-loc pause** at 40 m/min is found in 15 % (independent noise) and 60 %
  (AR 0.82) alone. In a full day it is found in 49 % and 39 % at 40 m/min, and
  86 % and 62 % at 80 m/min. It is not required.
- **Pauses inside a full day:** 5-loc pauses are found in 72–99 %, 10-loc
  pauses in 97.5–100 %.
- **City-block walks** have a Stop in about 1 in 5 (independent noise) or 1 in
  8 (AR 0.82).
- **Very slow drift is a Stop:** without noise, a Move starts at 1.25–10.75
  m/min, depending on accuracy (±5–40 m) and length (10 or 20 locs), far below
  a stroll.
- **Extreme position reach** (`rates.py --reach`, 200 seeds; indications, the
  thresholds of the tests hold at the default): at 10 min a city-block walk
  with independent noise has no Stop in 73 % (79 % at 30 min); at 120 min a
  5-loc pause at 40 m/min with AR 0.82 is found in 80 % (87 % at 30 min). Below
  the range it gets much worse, and the broad-prior form no longer holds.
- **Limitation:** a constant-velocity Move fits a car's turns poorly and
  yields chains of short Moves. That is fine, because only Stops matter.
- **Cost:** 14 × O(m²) per block, run on `Dispatchers.Default`.
- **Pipeline order:**
  1. set the hidden locs apart;
  2. segment the shown locs (T18);
  3. bridge (T12), with the hidden locs and the activity estimates as
     evidence;
  4. classify pauses (T19) on the bridged sequence.
- **Result:** `segmentTrack(locs, settings): List<TrackSegment>` over the
  shown locs, ordered by start time (a `Lone` loc within a segment's time span
  follows that segment), where a `TrackSegment` is one of:
  - **`Stop`** (3 or more locs), which becomes a stationary point after
    T12 bridging;
  - **`Move`** (3 or more locs), whose locs are drawn as single locs and
    which carries its velocity;
  - **`Lone`** (a single loc).

  `mergeStationaryPeriods` keeps its parameters: it sets the hidden locs
  apart, segments the rest and runs T12 bridging.
  The Timeline's Track column ([T17](timeline-and-activity-colors.md)) draws
  the segments.

### Bridging the segments
T12's bridging walks the items in the order of the result. Only a **period**
(`BridgeItem.Period`) can be its A or B:

| From the segmentation | In bridging |
|-----------------------|-------------|
| **Stop** segment | one period (`BridgeItem.Period`) |
| **Move** segment | each of its locs is a `BridgeItem.Lone` |
| `Lone` with usable accuracy (a same-time duplicate, or a loc in a block of fewer than 3 fitted locs) | `BridgeItem.Lone`: evidence or a possible outlier, never B |
| `Lone` without usable accuracy | `BridgeItem.Lone`, never B; as in T12 |
| Hidden loc | not an item; evidence only, as in T12 |

- **Stop–Move–Stop** can still be bridged, as T12 intends: a Move whose locs
  all pass the outlier (Šidák) test against the spot is GPS noise, and its
  locs become outliers of the bridged stop.
- **This changes T12,** where B may be a single loc. A stop needs at least 3
  fitted locs, and bridging must not bring 1-loc stops back. So the T12 test
  `aLoneFixCanBeTheSecondPartOfABridge` (5 still locs at minutes 0–4 and one
  at minute 10) changes its expectation: the loc at minute 10 is a block of its
  own, so the result is a stationary point and a single loc, not one point.
- **A `Lone` loc within a Stop's time span** is listed after that Stop, so it
  is treated as lying between that Stop and the next item: it is evidence for a
  bridge from that Stop, or an outlier candidate of it. It plays no part in a
  bridge that ends at that Stop.

### Effective sample size
T18 changes T12's n_eff to **n_eff = 1 + Σ tanh(Δt_i / (2τ))**, which is the
value for AR(1) errors with time constant τ. T12's 1 + Σ min(Δt, τ)/τ is
about 2× too high for them. τ stays `detection.errorCorrelationMinutes` and is
used for bridging only; the segmentation estimates its own ρ. For T12's
examples: 17 locs of ±12 m over 18 min give n_eff = 2.8 and ±7.2 m, and 7 locs
of ±16 m over 6 min give n_eff = 1.6 and ±12.7 m.

### Built (T18)
Choices made where the text above was open:
- **Code:** `domain.detection`: `segmentTrack` (which locs are fitted and the
  blocks), `Segmentation.kt` (`fitBlock`: the criterion and the dynamic
  program, a port of `seg.py`). `scripts/segmentation/fixtures.py` writes 300
  blocks with the reference's segments, ρ and cost, which the Kotlin tests
  must reproduce.
- **A Move's velocity** is the posterior mean of the slope, in metres per
  minute.
- **On the map and the Timeline** the locs of a Move are single points that
  carry the Move (`TrackMove`), after bridging: a Move that a bridge takes in
  is gone. The line pieces within a Move's span are drawn in its class, and
  tapping one selects the Move. The Timeline draws a Move as a thin spine.
- **Segment ticks** sit where a stop and a Move meet, not across a recording
  gap; Lone locs in between don't hide the boundary. The Move count is the
  number of Moves, so it is 0 with *Merge stationary periods* off.
- **A Lone loc within a stop's time span** comes after the stop, so the map's
  cursor, the agreement spans and the Timeline's cull allow for points that
  lie inside an earlier one.
- **Time:** the values of ρ are fitted in parallel, with the same result.
  1 440 locs in one block take about 0.2 s on the 4-core JVM test machine
  (0.6 s on one core).
  It grows with the square of a block's length, so a week recorded without a
  gap over `detection.maxGapMinutes` is about 50 times that (see TODO).

## Short pauses (T19)
- **Transport class of a Move:** `intervalClass`
  ([T16](timeline-and-activity-colors.md)) over the Move with `exclude = {Still,
  Unknown}`; if nothing else remains, the class is Unknown.
- **Neighbours:** the nearest Move before and after the stop (on the bridged
  sequence), skipping Lone locs, with no other Stop between, and each gap at
  most `detection.maxGapMinutes`. The same key serves for the block cut and
  for this adjacency. A Lone loc is never a pause.
- **Pause:** a Stop between two Moves of the same class (not Unknown) is a
  pause when either:
  - it is shorter than `detection.minStopMinutes` (default 3), for any
    class; or
  - both Moves are **Vehicle** and no On foot or Bicycle estimate's validity
    interval overlaps the stop, at any length. Parking means getting out, so
    a long stop in a car where Google never saw you walk is a jam or a wait.
    The long-pause rule applies to Vehicle only: a 10-minute stop between two
    On foot Moves is a bench or a shop, not a pause.
- **Filter:** the explore filter **Hide short pauses** is on by default.
  - On: a pause is not a stationary point. Its locs are drawn as small
    grey dots in the track line, and its tap card says "Pause (<class>)" with
    start, end and duration.
  - Off: it is a normal stationary point.

  The timeline draws pauses as hatched grey in the Track column.
- **New settings** ([T13](settings.md)): `detection.minStopMinutes` (3, range
  0.5–30) and `map.hidePauses` (true).

## Tickets

### T18: Segmentation · #41
**Blocked by:** T12 (#34), because bridging runs on its stops and it changes
T12's n_eff, and T13 (#36) for the settings.
- Test-first in `domain.detection`:
  - prefix-sum costs equal brute-force costs (property test on random
    tracks);
  - the DP result equals a brute-force optimum on small tracks (n ≤ 8);
  - a stop with noise gives one Stop;
  - noise-free, 10 and 20 locs at ±5, ±15 and ±40 m: a stroll (40 m/min in a
    straight line) gives one Move, a still phone one Stop;
  - gaps between fitted locs cut blocks, also when hidden or Lone locs lie in
    the gap;
  - shown locs without usable accuracy, the second of two same-time locs, and
    blocks of fewer than 3 fitted locs become Lone; hidden locs are not in the
    result;
  - n_eff follows the tanh formula (update T12's tests and code comments);
  - bridging: Stop–Move–Stop at one spot merges, and a Stop followed after a
    block gap by 1 or 2 locs at the same spot does not.
- **Required** simulation tests, on the result of the segmentation: 200 seeds
  each, seeded RNG, 1 loc/min, noise per axis with σ = accuracy / 1.510. AR ρ
  means AR(1) noise with that correlation between successive locs. If the
  implementer cannot reach a threshold, they report it and do not loosen the
  test. The measured rates come from `python3 scripts/segmentation/rates.py`
  (cases in `sim.py`; 400 seeds for the short still blocks and the block
  walk); the Kotlin tests use their own random numbers, so their rates differ
  a little. Speeds are a stroll (40 m/min) and normal walking (80 m/min).

  | Case | Success | Required | Measured |
  |------|---------|----------|----------|
  | Still phone, ±15 m, 3, 4, 5, 6, 8 and 12 locs, AR 0 and 0.82 | one Stop | ≥ 96 % each | 99–100 % |
  | Still phone, ±15 m, 60 and 200 locs, AR 0, 0.5, 0.7, 0.82, 0.9 | one Stop | ≥ 97 % each | 100 % |
  | City-block walk, 40–80 m/min, independent noise | no Stop | ≥ 72 % | 79 % |
  | City-block walk, AR 0.82 | no Stop | ≥ 82 % | 88 % |
  | (a) Straight walk, 40 and 80 m/min, 20 locs, ±40 m, independent | no Stop | ≥ 97 % each | 100 % |
  | (b) Stop, walk, stop, 40 m/min, independent | Stop, Move, Stop; change points within one loc | ≥ 91 % | 95.5 % |
  | (b) 40 m/min, AR 0.82 | the same | ≥ 96 % | 99.5 % |
  | (b) 80 m/min, independent | the same | ≥ 97 % | 100 % |
  | (b) 80 m/min, AR 0.82 | the same | ≥ 96 % | 99.5 % |
  | (d) Stop, short walk, stop, 40 and 80 m/min, AR 0 and 0.82 | a Move overlaps the walk | ≥ 96 % each | 99.5–100 % |
  | 5-loc pause, 40 m/min, independent | pause found | ≥ 90 % | 95 % |
  | 5-loc pause, 40 m/min, AR 0.82 | pause found | ≥ 80 % | 87 % |
  | 5-loc pause, 80 m/min, independent | pause found | ≥ 96 % | 99.5 % |
  | 5-loc pause, 80 m/min, AR 0.82 | pause found | ≥ 93 % | 97 % |
  | 10-loc pause, 40 and 80 m/min, AR 0 and 0.82 | pause found | ≥ 97 % each | 100 % |

  - **City-block walk:** 20–30 locs at one speed drawn uniformly from
    40–80 m/min, 4–6 right-angle turns (left or right); random start heading;
    accuracy uniform in 15–40 m per loc. The heading turns in the step into
    loc i, for indices i from 3 to n − 3 (counting from 0), at least 2 apart.
    In the AR case the AR(1) noise is on the standardised error (unit
    variance), which is then multiplied by each loc's σ_i.
  - **(b) and (d):** ±15 m; 30 locs still, then the walk in a straight line,
    then 30 locs still. The walk is 10 locs in (b) and 6 in (d); the second
    stop is one step past the last walking loc.
  - **Truth**, counting from 0: the walk is locs 30 to 29 + w for a walk of w
    locs. In (b) the Move's first loc is within 1 of 30 and the second Stop's
    first loc within 1 of 30 + w. In (d) some Move contains a walk loc.
  - **Pause:** ±15 m, a straight line: 10 locs walking, k locs still, 10 locs
    walking. The pause is found when some Stop shares at least 2 locs with it,
    and at least half of the shorter of the two.
- **Required full-day test**, as defined by `scripts/segmentation/day.py`:
  one block of 1 440 locs at 1 loc/min, ±15 m, at 40 and 80 m/min, AR 0 and
  0.82, 10 days per case.
  - A day: a long stop of 240 locs, then six pauses (two each of 3, 5 and 10
    locs, in random order), each between two walks of 8–19 locs that turn every
    5 locs. A long stop of 150 locs follows the second pause and one of 120 the
    fourth; the rest of the day is a last long stop.
  - In each case at least 95 % of the long stops are one Stop covering at least
    95 % of them, with no other Stop inside (measured 100 % of 400 in every
    case, over 100 days).
  - At 80 m/min at least 90 % of the walks have no Stop mostly inside them
    (measured 100 % independent, 97 % AR 0.82; at 40 m/min 99 % and 47 %,
    not required).
- Move colouring ([T20](timeline-and-activity-colors.md)): a Move's class is
  `intervalClass` over its span with `exclude = {Unknown}`, and its locs are
  drawn in that class; test a Move whose majority is Still and one with
  only Unknown estimates.
- Performance test: 1 440 locs (one day, one block) segment in under 1 s
  on the JVM test machine.
- The map and timeline use segments, including the map's segment ticks and
  Move count ([T23](labels-and-dashboard.md)). The segmentation calls
  `checkCancelled` as the merge does now.
- T12's bridging and n_eff tests are kept where their premise holds. Cases
  that depend on the old greedy join are re-derived under the new criterion, among them
  `twoVisibleOutliersNearTheSpotBetweenTheStopsMergeAsOutliers` and the
  greedy-join cases of `StationaryPeriodsTest`. The new expectations come from
  `python3 scripts/segmentation/bridge.py` on the same input, not from what the
  implementation happens to output. Tests of
  the join step itself are removed. The two-outliers case now gives one
  stationary point from minute 0 to 14 with 12 locs and 0 outliers: the two
  12 m jumps are part of the Stop.
- Docs:
  - the keys `detection.walkingSpeedMetersPerMinute` (int, default 80, range
    20–200, m/min) and `detection.positionReachMinutes` (int, default 30,
    range 10–120, min) in `defaults.json` and both settings docs
    ([spec](settings.md), [design](../design/settings.md));
  - [ui](../design/ui.md) and the glossary (segment, stop, move, block; fold
    its "from T18" notes into the entries, checked against what was built);
  - decisions;
  - mark the joining step of the [T11 spec](stationary-statistics.md) as
    replaced;
  - TODO.

### T19: Short pauses · #42
**Blocked by:** T18 (#41) and T16 (#39).
- Test-first:
  - the transport class of a Move by `intervalClass`, ignoring Still and
    Unknown;
  - a 1-minute stop between two Vehicle moves is a pause;
  - a 10-minute stop between Vehicle moves with no On foot or Bicycle
    estimate overlapping is a pause;
  - a 10-minute stop with On foot inside is not a pause;
  - On foot – 10-minute Still stop – On foot is not a pause; Bicycle the
    same;
  - On foot – 2-minute stop – On foot is a pause;
  - Vehicle before and On foot after is not a pause;
  - an Unknown class on both sides is not a pause;
  - a Lone loc between two Vehicle moves is not a pause;
  - the chain runs through bridging: a stop that swallowed a short Move is
    classified from the bridged sequence.
- The filter switch, the pause drawing and the tap card, and the timeline
  hatch.
- Docs: [ui](../design/ui.md), glossary (pause, transport class), decisions,
  TODO.

## Done when
T18 and T19 are merged with green checks and the docs describe what was
built.
