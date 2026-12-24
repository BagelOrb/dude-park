# Spec: Combined stop accuracy and bridging gaps between stops

**Status:** done; [T18](track-segmentation.md) replaced the joining of locs and the [n_eff formula](track-segmentation.md#effective-sample-size), and lets only a Stop be B in bridging · **Ticket:** T12 [#34](https://github.com/BagelOrb/dude-park/issues/34)

## Goal
The first phone test of T11 showed two problems with stationary points:
1. Two stops at one spot, 17:28–17:46 (17 locs, ±12 m) and 18:04–18:10
   (7 locs, ±16 m), stayed two points. Their circles almost coincide. The
   18-minute gap between them blocked the merge, because merging allows at
   most 5 minutes between locs. Hidden inaccurate locs, or tracking that was
   briefly off, leave such gaps.
2. A stop's accuracy is its best single loc, however many locs it merges.
   A stop of 17 locs over 18 minutes is known better than one loc.

## Accepted limitation
A trip away and back within 30 minutes that leaves no loc with an accuracy
and no moving activity estimate merges into one stop. This happens when
tracking was off, or when Activity Recognition was off and every loc was
hidden. Tracking on with Activity Recognition prevents it.

## Out of scope
Measuring the correlation time from the user's own data, which is a follow-up
in TODO. Gaps longer than 30 minutes. Bridging based on Activity Recognition
transitions, which comes with the battery loc.

## The statistical model (changes to [T11](stationary-statistics.md))
- **Correlated errors, decorrelating over time.** Successive GPS errors share
  most of their cause (the same satellites, the same reflections), but the
  shared part changes over minutes. The model uses a **correlation time τ =
  5 min** (`ERROR_CORRELATION_TIME`), the spacing at which two locs count as
  independent samples. A period's locs, in time order and without outliers,
  give **n_eff = 1 + Σ min(Δtᵢ, τ)/τ** over the intervals Δtᵢ between
  successive locs. Each interval adds at most one sample, so n_eff ≤ n, and a
  long gap with no locs adds only one. This is more generous than an AR(1)
  model with time constant τ (which gives 1.9 instead of 4.6 in the example
  below). τ is to be measured from real data (follow-up in TODO).
- **Period σ.** Let σ_iv² = 1 / Σ(1/σᵢ²) over the period's locs (outliers
  excluded); this is the inverse-variance result for independent errors. The
  period's σ is **σ_period² = σ_iv² · n / n_eff**:
  - one loc, or all locs at one moment (T = 0): σ_period² is the harmonic
    mean of the locs' σ², so there is no false gain;
  - locs spread over a long time: σ_period approaches σ_iv, the full
    1/√n gain.

  Example: 17 locs of ±12 m about a minute apart over 18 min give
  n_eff = 4.6, so ±12 m becomes **±5.6 m**. 7 locs of ±16 m over 6 min give
  n_eff = 2.2, so ±16 m becomes ±10.8 m. There is no floor for a persistent
  bias: very long stops approach the full 1/√n gain.
- **One σ everywhere.** σ_period replaces "smallest σ" in the join test, the
  same-spot test and the outlier test. Its 68 % radius (1.510 × σ_period) is
  the stationary point's accuracy, used for the accuracy circle and the tap
  card. So the circle shrinks as the stop gets longer, and the tests use the
  same uncertainty that the map shows.

## Behaviour details
- **Joining** is unchanged here (T18 [segmentation](track-segmentation.md) replaced it): a loc joins when it comes at most `MAX_GAP`
  (5 min) after the period's last loc, has an accuracy of at most
  `MAX_JOIN_ACCURACY`, and passes the χ² test.
- **Bridging** replaces T11's single-outlier bridging. It is one greedy walk
  from left to right. For the current period A (2 or more locs), try each
  later period B (1 or more locs) in time order, provided B starts at most
  `MAX_BRIDGE_GAP` = **30 min** after A ends. The first B that passes all of
  the following checks is merged with A, together with everything between
  them; the walk then goes on from the merged period. If no B passes, A is
  final.
  1. **Same spot:** |m_A − m_B|² ≤ c · (σ_A² + σ_B²).
  2. **No sign of movement in the locs between.** The locs between are
     every loc after A and before B: visible single locs, small periods,
     and locs that *Hide inaccurate locs* hid. A loc with accuracy > 0
     counts, whatever its size; a loc without accuracy carries no evidence
     and is skipped. Let m and σ_m be the combined A + B period. Take the
     largest z² = |x − m|² / (σ_x² + σ_m²) over these locs. With N = the
     loc count of A, B and the tested locs together, require
     p_any = 1 − (1 − exp(−z²_max/2))^N ≥ α. This is the Šidák test of T11,
     now over any number of locs between. The maximum is taken over the locs
     between only, and m and σ_m use A's and B's locs (n_eff over their
     combined intervals). It passes trivially when no loc between has an
     accuracy. Counting A and B in N is deliberately lenient: a single loc at
     z = 3 passes when N = 25, because a long stop makes one stray loc likely.
  3. **No sign of movement in the activity estimates.** No activity estimate
     with a time after A's end and before B's start has a moving type
     (`IN_VEHICLE`, `ON_BICYCLE`, `ON_FOOT`, `WALKING`, `RUNNING`) as its most
     likely type with confidence ≥ `MOVING_CONFIDENCE` = 50.
- **The merged period.**
  - Its mean and σ come from A's and B's locs, including locs of periods
    merged earlier.
  - Its times run from A's start to B's end.
  - Visible locs between, with or without accuracy, become its outliers,
    including the locs of periods between. They count in the loc count and in
    `outlierCount`, but not in n, n_eff, the mean or σ.
  - Hidden locs are not counted: they stay invisible.
- **Pipeline.** The steps are: time window, then merge (when on), then hide
  for display.
  - Merging receives all locs in the window and the accuracy limit (null when
    *Hide inaccurate locs* is off), plus the window's activity estimates.
    Locs above the limit never join or start a period and are not shown, but
    they serve as evidence between periods.
  - With merging off, *Hide inaccurate locs* filters the locs as before.
- **Code.** `domain.detection.mergeStationaryPeriods(locs, significance,
  accuracyLimit, estimates)`.
  - The constants `ERROR_CORRELATION_TIME`, `MAX_BRIDGE_GAP` and
    `MOVING_CONFIDENCE` become settings keys ([T13](settings.md)).
  - `TrackPoint.Stationary.accuracyMeters` is the combined accuracy.
  - The single-outlier bridging and its "N ≥ 4" special case are removed.

## Ticket

### T12: Combined accuracy and gap bridging · #34
- Test-first in `domain.detection`. Tests for the period σ:
  - n = 1 gives σ;
  - n locs at one time give the harmonic mean of their σ² (no gain);
  - n locs of equal σ at least τ apart give σ/√n;
  - the phone example: 17 × ±12 m over 18 min gives ±5.6 m (± 0.1);
  - a 30-min gap without locs adds one sample, not six.
- Bridging tests:
  - the phone case: A (17 locs) and B (7 locs) at one spot, 18 min apart,
    nothing between, merge into one period of 24;
  - the same with a 31-min gap does not merge;
  - one with an `IN_VEHICLE` 80 % estimate in the gap does not merge, and
    one with `STILL` 100 % does;
  - hidden inaccurate locs in the gap that are near the spot (within their
    large σ) allow the merge;
  - a hidden loc 2 km away (accuracy 200 m) blocks it;
  - two visible outliers near the spot between A and B merge, with
    `outlierCount` 2;
  - A and B at different spots never merge;
  - a merged period bridges again with a following C;
  - walking at 1 loc per minute merges nothing.
- T11 tests: keep the ones that still apply, and update the ones that relied
  on the smallest σ or the one-outlier rule.
- `MapViewModel`: the pipeline order (merging sees hidden locs, while the
  display does not), and the estimates passed in.
- Docs:
  - mark the [T11 spec](stationary-statistics.md) as superseded by this spec
    for the period σ and for bridging;
  - [ui](../design/ui.md) and the glossary (correlation time, effective
    sample size, bridging);
  - decisions;
  - TODO: phone verification, plus the follow-up "estimate τ from the
    user's still periods";
  - [versions](../development/build.md#versions).

## Done when
T12 is merged with green checks and the docs describe what was built.
