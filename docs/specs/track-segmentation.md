# Spec: Statistical track segmentation

**Status:** T18 built (see [Built (T18)](#built-t18)); [Less merging (T25)](#less-merging-t25) built (see [Built (T25)](#built-t25)); T19 postponed by the owner · **Tickets:** T18 [#41](https://github.com/BagelOrb/dude-park/issues/41), T25 [#73](https://github.com/BagelOrb/dude-park/issues/73), T19 [#42](https://github.com/BagelOrb/dude-park/issues/42)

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
- **Criterion:** one segmentation with its segment types, at one ρ, has

  **C = 2 Σ_{i≥1} ln(1 − ρ_i²) + Σ_segments c**

  (−2 ln of its posterior, up to a constant), where c comes from the prefix sums Q00 = Σ r0², Q01 = Σ r0 r1,
  Q11 = Σ r1², U0 = Σ r0 y, U1 = Σ r1 y (U0 and U1 are east–north vectors)
  and YY = Σ |y|² over the segment's locs:
  - **Stop:** c = YY − |U0|²/Q00 + 2 ln(1 + σ_p² Q00) + 2 ln 2
  - **Move:** c = c_Stop − |U1 − (Q01/Q00) U0|² / (S + 1/V²)
    + 2 ln(1 + V² S), with S = max(Q11 − Q01²/Q00, 0) and c_Stop of the same
    locs.

  The first term of C is the log-determinant of the whitening, over both axes.
  The segmentation (below) weighs every segmentation by e^(−C/2).
- **Physical constants:**
  - **V** = `detection.walkingSpeedMetersPerMinute`, default 80 (normal
    walking, about 5 km/h).
  - **σ_p** = V × `detection.positionReachMinutes`, default 30 (range
    10–120): how far you can plausibly be from where a segment's position prior
    is centred, expressed as minutes of walking. It is its own setting, so the
    bridge gap does not affect the segmentation.

  The slowest pace that still counts as walking (a stroll, Dutch *slenteren*)
  is about 2.5 km/h = 40 m/min. It is used in the tests, not in the model.
- **Minimum segment length:**
  - A **Stop** has at least `detection.minStopLocs` locs (default 5, range
    3–30): the owner's choice. Shorter Stops were the false stops in walks
    (see [Less merging](#less-merging-t25)).
  - A **Move** has at least 3 locs: 2 locs fit a velocity exactly, so 3 is
    the shortest run that can speak against a Move. Moves of 3 let a walk be
    cut at every street corner; with 5 a walk that turns every 1–4 min has
    more false Stops (see [Less merging](#less-merging-t25)).
  - A block with fewer than 3 fitted locs has no segment; its locs are
    `Lone`. A block of 3 up to `detection.minStopLocs` − 1 fitted locs is
    one Move.
- **Segmentation:** the posterior over all segmentations, then the
  segmentation that agrees with it. Five steps per block, all exact and
  O(m²) per ρ; a segment's cost is O(1) and depends on no other segment:
  1. **Costs** c_Stop(i..j) and c_Move(i..j) of every segment of at least its
     type's minimum length (above), for each ρ of the grid.
  2. **ρ:** the grid value with the largest marginal likelihood of the block,
     summed over all segmentations: the smallest
     Z(ρ) = 2 Σ_{i≥1} ln(1 − ρ_i²) − 2 ln F(m), where the forward sums are
     F(0) = 1 and F(j) = Σ over i of F(i−1) (e^(−c_Stop(i..j)/2) +
     e^(−c_Move(i..j)/2)). On a tie the smaller ρ wins. Compute in logs
     (log-sum-exp).
  3. **P(Stop)** of every loc at that ρ: the posterior probability that it
     lies in a Stop, by forward and backward sums (B(m) = 1,
     B(i−1) = Σ over j of (e^(−c_Stop(i..j)/2) + e^(−c_Move(i..j)/2)) B(j)):
     a Stop on i..j has probability F(i−1) e^(−c_Stop(i..j)/2) B(j) / F(m),
     and P(Stop) of a loc is the sum over the Stops that contain it.
  4. **Labels:** each loc is labelled Stop or Move, in runs of at least
     `detection.minStopLocs` Stop locs and 3 Move locs, so that the expected
     number of rightly labelled locs, Σ P(Stop) over Stop locs plus
     Σ (1 − P(Stop)) over Move locs, is largest: a dynamic program over runs,
     O(m) with running maxima, as `labels` in `seg.py`. For each end position,
     a run ending there starts at its best start (the earliest on a tie), and
     a Stop run is taken only when it beats the Move run strictly.
  5. **Segments:** the segmentation with the lowest Σ c whose Stops contain
     only Stop locs and whose Moves only Move locs (the dynamic program of
     T18 restricted to the runs: a Stop run may hold several Stops, a Move run
     several Moves). On a tie the earlier start wins.
- **ρ grid:** 14 values: 0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.65, 0.7, 0.75,
  0.8, 0.85, 0.9, 0.93. The grid is numerical resolution, not a tuned penalty
  (it is not a setting).
- **No α.** The segmentation has no significance level.
  `detection.significancePercent` keeps its role in bridging and outlier
  tests (T12) only.

### Where the criterion comes from
C = 2 Σ_{i≥1} ln(1 − ρ_i²) + Σ c is −2 ln of the posterior of one
segmentation, its segment types and ρ, up to a constant: the priors below
times the marginal likelihood of the whitened block. ρ is a nuisance
parameter estimated by its marginal likelihood over all segmentations (type-II
maximum likelihood); it is not integrated out.
- A segment's whitened rows are y = r0 a + r1 v + noise, per axis, with unit
  normal noise, a the position and v the velocity (v = 0 for a Stop).
- **Position:** a has a broad Gaussian prior with sd σ_p. Integrating it out,
  in the broad-prior form (σ_p² Q00 ≫ 1, the prior's mean drops out), gives
  YY − |U0|²/Q00 + 2 ln(1 + σ_p² Q00) over the two axes.
- **Velocity** of a Move: v has the prior N(0, V² I). Integrating it out too
  gives the two further terms of c_Move, where S is what is left of the time
  regressor after the position is fitted.
- **Priors on the segmentation:** all segmentations (with the minimum
  lengths) are equally likely, and a segment is as likely a Stop as a Move
  (the 2 ln 2). This uniform prior implies a distribution of the number of
  segments K (proportional to the number of segmentations with K segments
  times 2^(−K)); there is no further prior on K.

The integrals are exact; the two approximations are the broad-prior form and
the previous loc's residual at segment boundaries (above).

**Why the posterior and not the best segmentation:** the question asked of
each loc is whether you were stopped there. Under a loss that counts wrongly
labelled locs, the Bayes decision is the posterior probability summed over
all segmentations (step 3), not the single most probable segmentation. A
turning walk has many Move segmentations that share its probability (cuts
at different locs around each corner; that combinatorial mass comes from the
uniform prior over segmentations), while a Stop at a corner is one sharp
configuration; the best single segmentation can then pick the Stop although
most of the probability is on Moves. Step 4 is maximum expected
accuracy decoding with the minimum run lengths; step 5 only splits the runs
into segments, so the result is a consistent list of Stops and Moves.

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
than alone. A 5-loc pause at 40 m/min with AR 0.82 noise is found in 86.5 %
of cases alone and 66.5 % inside a day.

### Known limits
Full-day figures are from `day.py` (100 days); the others from `rates.py`.
- **A stroll with correlated noise in a day-long block:** at 40 m/min with
  AR 0.82, 32 % of the walks in the full-day simulation contain a false Stop
  (none at 80 m/min). The noise is correlated over minutes and ρ is fitted
  to the whole day, so a slow stretch looks like a drifting stop.
- **A stroll with poor accuracy:** with 15–40 m per loc, 4–5.5 % of strolls
  (40 m/min) through streets contain a Stop. The limit is the
  constant-velocity Move: around a corner it fits no better than a Stop.
- **Pauses shorter than `detection.minStopLocs`** are no Stop, by design. A
  3-loc pause in a full day is only found (0–31.5 %) when a longer Stop takes
  it in with the slow walk around it.
- **Pauses inside a full day:** 5-loc pauses are found in 66.5–98.5 % (the
  lower figures with AR 0.82), 10-loc pauses in 97.5–100 %.
- **Very slow drift is a Stop:** without noise, a Move starts at 1.25–10.75
  m/min, depending on accuracy (±5–40 m) and length (10 or 20 locs), far below
  a stroll.
- **Extreme position reach** (`rates.py --reach`, 200 seeds; indications, the
  thresholds of the tests hold at the default): at 10 min a city-block walk
  with independent noise has no Stop in 96.5 % (99 % at 30 min); at 120 min a
  5-loc pause at 40 m/min with AR 0.82 is found in 78.5 % (86.5 % at 30 min).
  Below the range it gets much worse, and the broad-prior form no longer
  holds.
- **Shorter loc intervals** (`rates.py --interval`, `tracking.fixIntervalSeconds`
  below the default 60 s): 5 locs then span less time, so a Stop needs less
  evidence. See the rates table in [Less merging](#less-merging-t25).
- **Limitation:** a constant-velocity Move fits a car's turns poorly and
  yields chains of short Moves. That is fine, because only Stops matter.
- **Cost:** per block, 14 forward passes (one per ρ) and one backward pass,
  each O(m²) with an exponential per term, then two O(m²) dynamic programs;
  run on `Dispatchers.Default`.
- **Pipeline order:**
  1. set the hidden locs apart;
  2. segment the shown locs (T18);
  3. bridge (T12), with the hidden locs and the activity estimates as
     evidence;
  4. classify pauses (T19) on the bridged sequence.
- **Result:** `segmentTrack(locs, settings): List<TrackSegment>` over the
  shown locs, ordered by start time (a `Lone` loc within a segment's time span
  follows that segment), where a `TrackSegment` is one of:
  - **`Stop`** (`detection.minStopLocs` or more locs, default 5), which
    becomes a stationary point after T12 bridging;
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
- **This changes T12,** where B may be a single loc. A stop needs at least
  `detection.minStopLocs` fitted locs, and bridging must not bring 1-loc stops
  back. So the T12 test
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
  blocks) and `Segmentation.kt` (`fitBlock`, the criterion; since T25 the
  dynamic programs are in `Posterior.kt`, see [Built (T25)](#built-t25)).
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
- **Time:** the values of ρ are fitted in parallel, with the same result (see
  [Built (T25)](#built-t25) for the times).
  It grows with the square of a block's length, so a week recorded without a
  gap over `detection.maxGapMinutes` is about 50 times that of a day (see
  TODO).

## Less merging (T25)
The owner found, on the phone, that walking locs were absorbed into stops:
"Walking at a normal pace should have none of the locs merged into one." GPS
jitter goes back and forth; a walk keeps its direction. The change: a Stop
needs `detection.minStopLocs` locs (default 5, the owner's choice), and the
labels follow the posterior over all segmentations instead of the single best
segmentation ([Model](#model-t18), steps 2–5).

### Diagnosis
- **Sampling:** the app records one loc per `tracking.fixIntervalSeconds`
  (default 60 s; `FusedLocationSource` sets the same minimum interval), as
  the simulations do. They were not sparser than the phone.
- **Correlated noise** was not the cause at 60 s: walks with AR 0.82 noise
  have fewer false Stops than with independent noise (table below, *before*).
- **Accuracy:** σ = accuracy / 1.510 is right for Android's accuracy (the
  radius that holds 68 % of a 2-D normal). A phone whose accuracy is
  optimistic is simulated with errors 1.5× larger than reported.
- **Cause: 3-loc Stops at street corners.** Over 3 locs (2 minutes) a walk
  that turns is an L. A constant-velocity Move fits an L about as badly as a
  Stop, and pays more for its prior (the velocity's Occam factor,
  2 ln(1 + V² S), about 7 for three locs at ±30 m). Walks that turn every
  1–4 minutes got a Stop in 0.8–7.3 % at 80 m/min and 9–24 % at 40 m/min
  (table below); city-block walks in 10–19 %.
- **What removes them:** at 60 s the 5-loc minimum alone removes nearly all
  of them at 80 m/min (15–40 m, independent noise: 92.7 → 99.85 % of walks
  without a Stop); the posterior alone, with a 3-loc minimum, only reaches
  93.4 %. The posterior
  ([why](#where-the-criterion-comes-from)) matters at shorter intervals,
  where 5 locs span less time (10 s, 80 m/min, 15–40 m: 93 % instead of 86 %
  with the minimum alone).

### Why these choices
- **5 locs for a Stop** is the owner's decision; as a setting it can be set
  back to 3. It removes nearly all false Stops at 80 m/min.
- **3 locs for a Move:** with 5, a walk cannot be cut at each corner, and
  false Stops come back (80 m/min, 15–40 m: 0.5 % of walks instead of 0.1 %;
  40 m/min: 8.2 % instead of 6.4 %, AR 0.82).
- **The posterior decision** adds a little at 60 s (40 m/min at 15–40 m,
  independent: 93.9 % instead of 93.2 % without a Stop) and more at shorter
  intervals (10 s, 80 m/min, 15–40 m, independent: 93 % instead of 86 %), and
  detects pauses as well as the best segmentation (5-loc pause, 40 m/min:
  96.0 % instead of 95.3 %, 88.4 % instead of 89.0 % with AR 0.82).
- **Not changed:** the prior odds of Stop and Move stay 1:1, the prior stays
  uniform over segmentations (with the distribution of the number of
  segments that implies; no further prior on it), and the ρ grid stays: no
  stated physical quantity sets them, and the cause above is not there.

### Rates
The 60 s walks are 4 000 seeds per case:
`python3 scripts/segmentation/rates.py --walks 4000`. *Before* is the T18
criterion on the same walks: the same command with `scripts/segmentation/seg.py`
taken from commit 36e5abe. A walk lasts 2–20 min (uniform; under 2 min it has
fewer than 3 locs, and 20 min covers a walk between two places) through
streets: straight legs of 1–4 min (80–320 m at normal pace, a city block or
two), right-angle turns left or right, one loc per interval from the start.
Accuracy per loc uniform in 5–25 m (a phone outdoors) or 15–40 m (poor, up to
the hiding limit's range); "error 1.5×": the real error is 1.5 times what the
accuracy says. AR 0.82 is the correlation per minute (ρ^(interval/1 min)
between locs). Success: no Stop.

| Walk, 60 s | Before | After |
|------------|--------|-------|
| 80 m/min, 5–25 m, AR 0 / 0.82 | 98.8 / 99.2 % | 100 / 100 % |
| 80 m/min, 15–40 m, AR 0 / 0.82 | 92.7 / 96.0 % | 99.8 / 99.9 % |
| 80 m/min, 5–25 m, error 1.5×, AR 0 / 0.82 | 97.8 / 98.9 % | 100 / 100 % |
| 40 m/min, 5–25 m, AR 0 / 0.82 | 88.0 / 90.9 % | 99.4 / 99.5 % |
| 40 m/min, 15–40 m, AR 0 / 0.82 | 76.3 / 79.5 % | 93.9 / 93.6 % |
| 40 m/min, 5–25 m, error 1.5×, AR 0 / 0.82 | 83.3 / 88.5 % | 99.2 / 99.2 % |

Shorter intervals, indications (400 seeds, `rates.py --interval`; independent
noise at 10 s is pessimistic, real errors 10 s apart are strongly
correlated):

| Walk, 80 m/min | 30 s before | 30 s after | 10 s before | 10 s after |
|----------------|-------------|------------|-------------|------------|
| 5–25 m, AR 0 / 0.82 | 93.2 / 97.8 % | 100 / 99.8 % | 88.5 / 99.0 % | 98.5 / 100 % |
| 15–40 m, AR 0 / 0.82 | 80.8 / 94.8 % | 98.0 / 99.5 % | 80.5 / 98.0 % | 92.8 / 100 % |
| 5–25 m, error 1.5×, AR 0 / 0.82 | 88.5 / 94.5 % | 99.2 / 99.8 % | 82.8 / 98.5 % | 93.0 / 100 % |

At 40 m/min after: 30 s 86.5–97 %, 10 s 75–99 % (before 69–86 % and 63–95 %).

Other cases, 4 000 seeds each (`python3 scripts/segmentation/rates.py 4000`;
*before* with the 36e5abe `seg.py` as above, where "found" is the same
criterion):

| Case | Before | After |
|------|--------|-------|
| Still phone, 3 and 4 locs | one Stop, 98.4–100 % | one Move, 100 % (by design) |
| Still phone, 5–12 locs; 60 and 200 locs | one Stop, 99.8–100 % | one Stop, 99.8–100 % |
| City-block walk, AR 0 / 0.82: no Stop | 80.7 / 89.8 % | 98.7 / 99.2 % |
| (b) stop, walk, stop | 93.8–99.8 % | 95.5–99.8 % |
| 3-loc pause found, alone, 40 m/min | 20–53 % | — (shorter than a Stop) |
| 5-loc pause, 40 m/min, AR 0 / 0.82 | 96.7 / 89.1 % | 96.0 / 88.4 % |
| 5-loc pause, 80 m/min, AR 0 / 0.82 | 99.5 / 95.2 % | 99.2 / 95.2 % |
| 10-loc pause | 99.4–100 % | 99.5–100 % |

Full day (`day.py`, 100 days per case; walks: 1 200, pauses of each length:
200, long stops: 400). "No loc in a Stop" counts every loc of the walk except
its last, which lies where the next stay is; the first loc after a stay
and the one before arriving are one step from the stop, so a stroll's walks
lose one of those to a stop in about 1 in 5.

| Day | Before | After |
|-----|--------|-------|
| Long stops: one Stop | 100 % | 100 % |
| 80 m/min walks, AR 0 / 0.82: no Stop inside | 100 / 97.3 % | 100 / 100 % |
| 80 m/min walks, AR 0 / 0.82: no loc in a Stop | 99.3 / 97.3 % | 99.2 / 100 % |
| 40 m/min walks, AR 0 / 0.82: no Stop inside | 99.1 / 47.3 % | 99.8 / 68.4 % |
| 40 m/min walks, AR 0 / 0.82: no loc in a Stop | 76.9 / 47.0 % | 77.8 / 67.9 % |
| 3-loc pauses, 40 / 80 m/min, AR 0 | 48.5 / 85.5 % | 31.5 / 1 % |
| 3-loc pauses, 40 / 80 m/min, AR 0.82 | 38.5 / 61.5 % | 3 / 0 % |
| 5-loc pauses, 40 / 80 m/min, AR 0 | 92 / 99 % | 93.5 / 98.5 % |
| 5-loc pauses, 40 / 80 m/min, AR 0.82 | 72 / 93 % | 66.5 / 70.5 % |
| 10-loc pauses | 97.5–100 % | 97.5–100 % |

The price is short pauses: a 5-loc pause in a day with correlated noise is
found less often (93 → 70.5 % at 80 m/min), because it now needs all five
locs to look still instead of three.

### Ticket T25: Less merging · [#73](https://github.com/BagelOrb/dude-park/issues/73)
**Blocked by:** nothing (T18 is built).
- Settings: `detection.minStopLocs` (int, default 5, range 3–30, locs) in
  `defaults.json`, both settings docs ([spec](settings.md),
  [design](../design/settings.md)) and the Settings screen's detection group.
  Wire it as the other detection keys: a `SettingKey` in `SettingKeys`, a field of
  `DetectionSettings`, and from there into `fitBlock` (with V and the reach,
  in `SegmentationPriors` or next to it). No settings migration: it is a new
  key, and a missing key reads as its default, so older settings, backups and
  imported files get 5.
- `Segmentation.kt`: the five steps of [Model](#model-t18), ported from
  `seg.py` (`costs`, `forward`, `stop_probability`, `labels`, `segment`,
  `fit`): separate minima (Stop from the setting, Move 3), ρ by the marginal
  likelihood, P(Stop) by forward and backward sums in logs, the labels and the
  restricted dynamic program, with the ties of the Model. `BlockFit` gives
  the segments, ρ, z (−2 ln of the marginal likelihood at ρ, with the
  log-determinant) and P(Stop) per loc. A block of 3 to
  `detection.minStopLocs` − 1 fitted locs is one Move.
- Test-first:
  - forward sums equal brute force over all segmentations, and P(Stop)
    equals brute force, on small blocks (n ≤ 9);
  - `scripts/segmentation/fixtures.py` writes
    `app/src/test/resources/segmentation/posterior-reference.txt` (300
    blocks: locs, ρ, z, P(Stop) per loc, segments). The Kotlin fit gives the
    same segments and ρ exactly, z within 10⁻⁷ relative and P(Stop) within
    10⁻⁷. Delete the old `reference.txt` and its test;
  - noise-free: a Move first appears at the speeds of `rates.py` (10 locs:
    1.75, 4.5, 10.75 m/min at ±5, 15, 40 m; 20 locs: 1.25, 3.0, 7.0);
  - a still phone of 3 and 4 locs is one Move, of 5 one Stop;
  - `detection.minStopLocs` = 3 lets a 3-loc still block be a Stop.
- **Existing tests with Stops of 3 or 4 locs** (for example
  `StationaryPeriodsTest.threeFixesMergeIntoOneStationaryPointAtTheWeightedMeanWithTheFirstTime`
  and `aStrayFixAmongFourIsPartOfTheStop`, and bridging or track-detection
  cases): where the test is about something else (weighting, outliers,
  bridging), keep its premise by setting `detection.minStopLocs` = 3 in it.
  Where the short Stop is the point, take the new expectation from
  `python3 scripts/segmentation/bridge.py` on the same input, never from what
  the implementation outputs. `SegmentationSimulationTest` and
  `SegmentationDayTest` take the tables below.
- **Required** simulation tests, on the result of the segmentation: seeded
  RNG, 1 loc/min, noise per axis with σ = accuracy / 1.510; AR ρ means AR(1)
  noise with that correlation between successive locs. If the implementer
  cannot reach a threshold, they report it and do not loosen the test. The
  measured rates are from `rates.py 4000`; the Kotlin tests use their own random
  numbers, so their rates differ a little. Thresholds are a few points below
  the measured rate (the 200- or 400-seed sampling error), except the owner's
  walking requirement.

  | Case | Seeds | Success | Required | Measured |
  |------|-------|---------|----------|----------|
  | **Walk, 80 m/min**, each accuracy case (5–25 m, 15–40 m, 5–25 m with error 1.5×), AR 0 and 0.82 | 400 | no Stop | **≥ 99 % each** (owner) | 99.8–100 % |
  | Walk, 40 m/min, 5–25 m (also with error 1.5×), AR 0 and 0.82 | 400 | no Stop | ≥ 97 % each | 99.2–99.5 % |
  | Walk, 40 m/min, 15–40 m, AR 0 and 0.82 | 400 | no Stop | ≥ 90 % each | 93.6–93.9 % |
  | Still phone, ±15 m, 5, 6, 8 and 12 locs, AR 0 and 0.82 | 400 | one Stop | ≥ 96 % each | 99.8–100 % |
  | Still phone, ±15 m, 3 and 4 locs, AR 0 and 0.82 | 400 | one Move | ≥ 99 % each | 100 % |
  | Still phone, ±15 m, 60 and 200 locs, AR 0, 0.5, 0.7, 0.82, 0.9 | 200 | one Stop | ≥ 97 % each | 99.9–100 % |
  | City-block walk, AR 0 and 0.82 | 400 | no Stop | ≥ 96 % each | 98.7–99.2 % |
  | (a) Straight walk, 40 and 80 m/min, 20 locs, ±40 m, independent | 200 | no Stop | ≥ 97 % each | 100 % |
  | (b) Stop, walk, stop, 40 m/min, independent | 200 | Stop, Move, Stop; change points within one loc | ≥ 91 % | 95.5 % |
  | (b) 40 m/min AR 0.82; 80 m/min AR 0 and 0.82 | 200 | the same | ≥ 96 % each | 99.5–99.8 % |
  | (d) Stop, short walk, stop, 40 and 80 m/min, AR 0 and 0.82 | 200 | a Move overlaps the walk | ≥ 96 % each | 98.8–100 % |
  | 5-loc pause, 40 m/min, independent | 200 | pause found | ≥ 90 % | 96.0 % |
  | 5-loc pause, 40 m/min, AR 0.82 | 200 | pause found | ≥ 80 % | 88.4 % |
  | 5-loc pause, 80 m/min, independent | 200 | pause found | ≥ 96 % | 99.2 % |
  | 5-loc pause, 80 m/min, AR 0.82 | 200 | pause found | ≥ 92 % | 95.2 % |
  | 10-loc pause, 40 and 80 m/min, AR 0 and 0.82 | 200 | pause found | ≥ 97 % each | 99.5–100 % |

  - **Walk:** as `sim.street_walk` and [Rates](#rates): 2–20 min, legs of
    1–4 min with right-angle turns between loc times, accuracy per loc
    uniform in the range; the AR(1) noise is on the standardised error (unit
    variance), multiplied by each loc's σ_i (and by 1.5 in the error-1.5×
    case).
  - **City-block walk:** 20–30 locs at one speed drawn uniformly from
    40–80 m/min, 4–6 right-angle turns (left or right); random start heading;
    accuracy uniform in 15–40 m per loc. The heading turns in the step into
    loc i, for indices i from 3 to n − 3 (counting from 0), at least 2 apart.
    The AR noise as in the walk.
  - **(b) and (d):** ±15 m; 30 locs still, then the walk in a straight line,
    then 30 locs still. The walk is 10 locs in (b) and 6 in (d); the second
    stop is one step past the last walking loc. Counting from 0, the walk is
    locs 30 to 29 + w for a walk of w locs. In (b) the Move's first loc is
    within 1 of 30 and the second Stop's first loc within 1 of 30 + w. In (d)
    some Move contains a walk loc.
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
    95 % of them, with no other Stop inside (measured 100 %).
  - At 80 m/min at least 99 % of the walks have no Stop mostly inside them
    (measured 100 %), and at least 96 % have no loc in a Stop but for their
    last (measured 99.2 % independent, 100 % AR 0.82; 10 days are 120 walks,
    so 99 % would fail by chance). Not required at 40 m/min (68.4–99.8 % and
    67.9–77.8 %).
- Performance: 1 440 locs in one block segment in under 1 s on the JVM test
  machine (as T18); report the time. The forward sums need an exponential
  per term (about 14 × m² for a day, plus one backward pass), where T18's
  minimum needed none. Keep the 14 values of ρ in parallel; compute each
  log-sum-exp per end (or start) in two passes (one for the maximum, one for
  the exponentials) without an (m+1)² matrix (`seg.py` builds one for
  clarity; the port should not); make the labelling step O(m) as in
  `seg.py`. The TODO on week-long blocks becomes more pressing.
- Docs: glossary (Stop, stationary period, stationary point: at least
  `detection.minStopLocs` locs), this spec's status, decisions, TODO.

### Built (T25)
Choices made where the text above was open:
- **Code:** `Segmentation.kt` has the costs and `fitBlock`; `Posterior.kt` the
  forward sums, P(Stop) from the backward sums, the labels and the segments
  within them. The stop probability is not shown anywhere. The Kotlin tests
  reproduce the 300 blocks of `segmentation/posterior-reference.txt`.
- **A block too short for a Stop** is one Move also when the setting is above
  6 and two or more Moves would be cheaper (`seg.py` does the same).
- **Speed:** ln(1 + x) is computed as written (not `ln1p`), and a term of a
  log-sum-exp below exp(−50) of the largest is skipped; both are below the
  rounding of a double. 1 440 locs in one block take about 0.15 s on the
  4-core JVM test machine (0.4 s on one core).
- **Rates** of the Kotlin tests are within about 1 percentage point of the
  required table's measured ones (4 000 seeds each).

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
    class (since [T25](#less-merging-t25) a Stop has at least
    `detection.minStopLocs` (5) locs, so at the default 60 s interval every
    Stop lasts at least 4 min and this case never applies; re-think it before
    T19 is scheduled); or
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
- **Required** simulation and full-day tests: replaced by those of the
  [Less merging](#ticket-t25-less-merging--73) ticket.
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
