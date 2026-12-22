# Spec: Statistical track segmentation

**Status:** T18 revised (ML-BIC), to be built; T19 postponed by the owner · **Tickets:** T18 [#41](https://github.com/BagelOrb/dude-park/issues/41), T19 [#42](https://github.com/BagelOrb/dude-park/issues/42)

## Goal
Find the most likely explanation of the GPS track as a sequence of **stops**
and **movement**, with no hand-tuned penalty.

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
- **Segment misfit** (residual sum of squares over both axes), from the
  prefix sums Q00 = Σ r0², Q01 = Σ r0 r1, Q11 = Σ r1², U0 = Σ r0 y,
  U1 = Σ r1 y (U0 and U1 are east–north vectors) and YY = Σ |y|²:
  - Stop: RSS = YY − |U0|² / Q00;
  - Move: RSS = YY − (|U0|² Q11 − 2 Q01 U0·U1 + |U1|² Q00) / det, with
    det = Q00 Q11 − Q01². With distinct times det is above 0 except by
    coincidence; a run with det ≤ 0 is not a Move.

  Time is centred on the mean time of the block's fitted locs, as doubles (squared epoch times
  would lose precision).
- **Criterion (ML-BIC):** ρ and the segmentation are chosen jointly, as the
  pair with the lowest

  **RSS(ρ) + 2 Σ_i ln(1 − ρ_i²) + Σ_segments (k + 1) · ln m**

  - The second term is the log-determinant of the whitening, over both axes,
    with the sum over all locs but loc 0.
  - m is the number of the block's fitted locs. Each segment costs its k parameters plus one for
    its change point: 3 ln m for a Stop, 5 ln m for a Move.
- **Minimum segment length:** 3 locs, for Stop and Move alike. This is a
  design choice:
  - a 1-loc Stop has zero residual and acts as a free outlier dummy, and
    BIC's asymptotics under-penalise segments that do not grow with the data;
  - 2 locs is the smallest length that identifies a velocity, but as the
    Stop minimum it fails the block walk (48 % with independent noise, 60 %
    with AR 0.82);
  - 3 is the same minimum as for a Move, so the two segment types are treated
    symmetrically.

  A block with fewer than 3 fitted locs has no segment; its locs are `Lone`.
- **Segmentation:** an exact O(m²) dynamic program per ρ.
  - F(j) = min over i of F(i−1) + min(cost_S(i..j), cost_M(i..j)), with
    j − i + 1 ≥ 3. A segment's cost (RSS + (k + 1) ln m) is O(1) and depends
    on no other segment.
  - On a tie, Stop beats Move, the earlier start beats the later one, and the
    smaller ρ beats the larger.
- **ρ grid:** 14 values: 0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.65, 0.7, 0.75,
  0.8, 0.85, 0.9, 0.93. The grid is numerical resolution, not a tuned penalty
  (it is not a setting).
- **No α.** BIC has no significance level. Its implied nominal size for Move
  against Stop on the same locs is α = 1/m (the penalty differs by 2 ln m, a
  χ² with 2 degrees of freedom): 1.7 % at m = 60, 0.5 % at m = 200.
  `detection.significancePercent` keeps its role in bridging and outlier
  tests (T12) only.
- **Limits of the accuracy:** short tracks are decided less reliably: a still
  phone at 60 locs is one Stop in 90–94 % of simulations, and a city-block
  walk has no Stop in 82 % with independent noise, both below 95 %. A variant
  with tuned constants reached 96.5–99 % on the 60-loc still phone but only
  90.5 % on the independent-noise walk; it was rejected by the owner's rule of
  no ad hoc constants.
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
  - a slow drift stays a Stop: 20 locs at 1 loc/min, ±40 m, moving exactly
    1 m/min in a straight line without noise, give one Stop; at 5 m/min they
    give one Move;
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
  means AR(1) noise with that correlation between successive locs. If the implementer cannot reach a
  threshold, they report it and do not loosen the test. The measured rates
  come from `python3 scripts/segmentation/rates.py` (cases in `sim.py`); the
  Kotlin tests use their own random numbers, so their rates differ a little.

  | Case | Success | Required | Measured |
  |------|---------|----------|----------|
  | Still phone, ±15 m, 200 locs, AR ρ ∈ {0, 0.5, 0.7, 0.82, 0.9} | one Stop | ≥ 95 % each | 98–99 % |
  | Still phone, the same with 60 locs | one Stop | ≥ 85 % each | 90–94 % |
  | City-block walk, independent noise | no Stop | ≥ 77 % | 82 % |
  | City-block walk, AR 0.82 | no Stop | ≥ 90 % | 94 % |
  | (a) Straight walk, 20 locs, 50 m/min, ±40 m, independent | no Stop | ≥ 95 % | 98.5 % |
  | (b) Stop, walk, stop, independent | Stop, Move, Stop; change points within one loc (below) | ≥ 89 % | 93.5 % |
  | (b) the same, AR 0.82 | the same | ≥ 87 % | 92 % |
  | (d) Stop, short walk, stop, independent | a Move overlaps the walk | ≥ 97 % | 100 % |
  | (d) the same, AR 0.82 | the same | ≥ 96 % | 99 % |

  - **City-block walk:** 20–30 locs at one speed from 50–80 m/min, 4–6
    right-angle turns (left or right); random start heading; accuracy uniform
    in 15–40 m per loc. The heading turns in the step into loc i, for indices i
    from 3 to n − 3 (counting from 0), at least 2 apart. In the AR case the
    AR(1) noise is on the standardised error (unit variance), which is then
    multiplied by each loc's σ_i.
  - **(b) and (d):** ±15 m; 30 locs still, then the walk in a straight line,
    then 30 locs still. The walk is 10 locs at 60 m/min in (b) and 6 locs at
    50 m/min in (d); the second stop is one step past the last walking loc.
  - **Truth**, counting from 0: the walk is locs 30 to 29 + w for a walk of w
    locs. In (b) the Move's first loc is within 1 of 30 and the second Stop's
    first loc within 1 of 30 + w. In (d) some Move contains a walk loc.
- Move colouring ([T20](timeline-and-activity-colors.md)): a Move's class is
  `intervalClass` over its span with `exclude = {Unknown}`, and its locs are
  drawn in that class; test a Move whose majority is Still and one with
  only Unknown estimates.
- Performance test: 1 440 locs (one day, one block) segment in under 1 s
  on the JVM test machine.
- The map and timeline use segments.
- T12's bridging and n_eff tests are kept where their premise holds. Cases
  that depend on the old greedy join are re-derived under ML-BIC, among them
  `twoVisibleOutliersNearTheSpotBetweenTheStopsMergeAsOutliers` and the
  greedy-join cases of `StationaryPeriodsTest`. The new expectations come from
  `python3 scripts/segmentation/bridge.py` on the same input, not from what the
  implementation happens to output. Tests of
  the join step itself are removed.
- Docs:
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
