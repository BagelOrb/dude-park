# Spec: Statistical track segmentation

**Status:** ready · **Tickets:** T18 [#41](https://github.com/BagelOrb/dude-park/issues/41), T19 [#42](https://github.com/BagelOrb/dude-park/issues/42)

## Goal
Find the most likely explanation of the GPS track as a sequence of **stops**
and **movement**, with one significance level α.

The current merge grows a stop greedily, one fix at a time. A slow walk whose
fixes are close together compared with their accuracy (for example 50 m/min
at ±40 m) therefore becomes a chain of small stops. This spec replaces the
greedy *joining* step with an optimal segmentation that compares a stop model
against a movement model.

T19 then hides short pauses inside one kind of transport, such as a traffic
light in a car, so they are not taken for parking.

[T12](still-period-gaps.md) stays as written, and is built first:
- the period σ with n_eff;
- bridging stops at one spot across gaps.

T18 changes only how the first stops are found. Bridging then runs on those
stops.

## Out of scope
- Curved-motion models (splines, Kalman smoothing).
- Speed limits per transport type.
- Using raw accelerometer data.
- Parking-candidate logic (the future default and candidates modes). It uses
  these segments later.

## Model (T18)
- **Coordinates:** east and north in metres from the block's first fix,
  using an equirectangular projection (exact enough over a few km).
- **Fix error:** fix i has σᵢ = accuracyᵢ / 1.510 per axis (T11) and
  weight wᵢ = 1/σᵢ².
- **Two segment models** for a run of fixes i..j:
  - **Stop:** a constant position, the weighted mean. It has k = 2
    parameters. Its misfit is χ²_S = Σ wᵢ |pᵢ − p̄|².
  - **Movement:** constant velocity, fitted by weighted least squares of east
    and north against time. It has k = 4 parameters and needs at least 3
    fixes. Its misfit is χ²_M = Σ wᵢ |pᵢ − (a + b·tᵢ)|².
- **Correlated errors:** the misfit is scaled by κ = n_eff / n. This uses the
  n_eff of [T12](still-period-gaps.md), so correlated fixes don't count as
  independent evidence.
- **Penalty from α:** each parameter costs c/2, with c = −2 ln α (the χ² with
  2 degrees of freedom at α, as in T11). A segment's cost is
  κ·χ² + c·k/2. With this cost:
  - movement beats a stop over the same fixes exactly when
    κ·(χ²_S − χ²_M) > c, which is the likelihood-ratio test for a velocity
    ≠ 0 at level α;
  - splitting one stop in two (+2 parameters) wins exactly when it lowers
    κ·χ² by more than c, which is the same test for two different
    positions.

  So one α still governs everything. The test ignores that the split point
  is chosen from many: this makes splits slightly easier than α, and it is
  accepted.
- **Segmentation:** dynamic programming finds the sequence of segments with
  the lowest total cost.
  - F(j) = min over i of F(i−1) + min(cost_S(i..j), cost_M(i..j)).
  - Each segment's cost is O(1) from prefix sums of w, w·x, w·y, w·x²,
    w·y², w·t, w·t², w·t·x, w·t·y and min(Δt, τ).
- **Blocks:** the track is first cut into blocks wherever two fixes are more
  than `detection.maxGapMinutes` apart. No segment spans such a gap, and
  T12's bridging handles gaps between stops. Each block costs O(m²) for m
  fixes, which is fine for days of continuous tracking. The work runs on
  `Dispatchers.Default`.
- **Fixes without usable accuracy** (none, ≤ 0, or above
  `detection.maxJoinAccuracyMeters`) are left out of the fit and shown as
  single fixes. With *Hide inaccurate fixes* on, they are already gone.
- **Result:** `segmentTrack(fixes, settings): List<TrackSegment>`, where a
  `TrackSegment` is one of:
  - **`Stop`** (2 or more fixes), which becomes a stationary point after
    T12 bridging;
  - **`Move`** (3 or more fixes), whose fixes are drawn as single fixes and
    which carries its velocity;
  - **`Lone`** (a single fix).

  `mergeStationaryPeriods` becomes segmentation followed by T12 bridging.
  The Timeline's Track column ([T17](timeline-and-activity-colors.md)) draws
  the segments.

## Short pauses (T19)
- **Transport class of a Move:** the activity class
  ([T16](timeline-and-activity-colors.md)) that holds the most of its time.
  Still and Unknown are ignored; if nothing else remains, the class is
  Unknown.
- **Pause:** a Stop is a pause when two things hold:
  - The Moves directly before and after it (each within
    `detection.maxGapMinutes`) have the **same transport class**, and that
    class is not Unknown.
  - Either it lasts less than `detection.minStopMinutes` (default 3), or no
    estimate during it is On foot or Bicycle. Parking means getting out, so a
    long stop in a car where Google never saw you walk is a jam or a wait,
    not parking.
- **Filter:** the explore filter **Hide short pauses** is on by default.
  - On: a pause is not a stationary point. Its fixes are drawn as small
    grey dots in the track line, and its tap card says "Pause (<class>)" with
    start, end and duration.
  - Off: it is a normal stationary point.

  The timeline draws pauses as hatched grey in the Track column.
- **New settings** ([T13](settings.md)): `detection.minStopMinutes` (3, range
  0.5–30) and `map.hidePauses` (true).

## Tickets

### T18: Segmentation · #41
**Blocked by:** T12 (#34), because it uses n_eff and bridging on top, and T13
(#36) for the settings.
- Test-first in `domain.detection`:
  - prefix-sum costs equal brute-force costs (property test on random
    tracks);
  - the DP result equals a brute-force optimum on small tracks (n ≤ 8);
  - a stop with noise gives one Stop;
  - a 50 m/min walk at ±40 m gives Move(s) and no Stop; this is the case
    that failed on the phone;
  - a walk along an L-shaped path gives no Stop;
  - stop, walk, stop gives Stop, Move, Stop, with change points within one
    fix of the truth;
  - a slow drift below the test's power stays a Stop (documented);
  - α = 1 % gives fewer segments than α = 10 %;
  - gaps cut blocks;
  - inaccurate fixes become Lone.
- Performance test: 1 440 fixes (one day, one block) segment in under 1 s
  on the JVM test machine.
- The map and timeline use segments. T12's tests keep passing, with the stop
  inputs now coming from segmentation.
- Docs:
  - [ui](../design/ui.md) and the glossary (segment, stop, move, block);
  - decisions;
  - mark the joining step of the [T11 spec](stationary-statistics.md) as
    replaced;
  - TODO.

### T19: Short pauses · #42
**Blocked by:** T18 (#41) and T16 (#39).
- Test-first:
  - the transport class of a Move by majority time, ignoring Still and
    Unknown;
  - a 1-minute stop between two Vehicle moves is a pause;
  - a 10-minute stop between Vehicle moves with no On-foot estimate is a
    pause;
  - a 10-minute stop with On foot inside is not a pause;
  - Vehicle before and On foot after is not a pause;
  - an Unknown class on both sides is not a pause.
- The filter switch, the pause drawing and the tap card, and the timeline
  hatch.
- Docs: [ui](../design/ui.md), glossary (pause, transport class), decisions,
  TODO.

## Done when
T18 and T19 are merged with green checks and the docs describe what was
built.
