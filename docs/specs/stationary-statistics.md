# Spec: Accuracy filter and statistical stationary merging

**Status:** done; the period σ and the bridging are superseded by [combined stop accuracy and bridging](still-period-gaps.md) (T12); the greedy joining step is replaced by [optimal segmentation](track-segmentation.md) (T18) · **Ticket:** T11 [#30](https://github.com/BagelOrb/dude-park/issues/30)

## Goal
Two improvements to explore mode's filters:
1. Hide fixes whose accuracy is too poor to be useful (on by default).
2. Make *Merge stationary periods* statistically sound, with one
   significance level α (default 5 %) instead of the hand-picked 2× gate.
   A single outlier inside a long still period should no longer split it.

## Out of scope
Runs of 2 or more outliers between periods. Correlation between successive
GPS errors, which is handled conservatively (below) rather than modelled.
Saving the settings across app restarts, which comes with preferences.

## User stories
1. In **Filters** a switch **Hide inaccurate fixes** is on by default. With it
   on, fixes with accuracy worse than the limit (default 50 m) or with no
   accuracy are not shown and play no part in merging.
2. Two still periods at the same spot, separated by one fix that jumped away,
   become one stationary point when that jump is plausible as GPS noise for a
   period that long. Tapping the point shows "1 outlier" among its fixes.
3. Under **Advanced** in the sheet I can set the significance level α (1 %,
   5 %, 10 %; default 5 %) and the accuracy limit (20, 50, 100, 200 m;
   default 50 m).

## The statistical model
- **Fix error.** Android's accuracy `a` is the radius of 68 % confidence.
  The model is a 2-D isotropic normal error with standard deviation σ per
  axis. The distance r from the true position then follows a Rayleigh
  distribution, P(r ≤ a) = 1 − exp(−a²/2σ²) = 0.68, so
  **σ = a / √(2 ln(1/0.32)) ≈ a / 1.510**.
- **Test statistic.** If two estimates of the same point have errors σ₁ and
  σ₂, their difference d satisfies |d|²/(σ₁² + σ₂²) ~ χ² with 2 degrees of
  freedom, whose survival function is p = exp(−x/2). The difference is
  "significant at α" when p < α, that is when
  **|d|² > c · (σ₁² + σ₂²), with c = −2 ln α** (c = 5.99 at α = 5 %).
- **Period error.** Successive GPS fixes share most of their error, because
  the same satellites are seen through the same surroundings. Averaging n of
  them does not shrink the error by √n. A period's σ is therefore the
  smallest σ among its fixes, the same rule the map already uses for the
  period's accuracy circle. Its position stays the inverse-variance
  weighted mean. The Šidák correction below also assumes independent
  errors, so bridging is slightly lenient; the conservative period σ offsets
  this.

## Behaviour details
- **Pipeline.** The steps run in this order: time window (T10), then
  *Hide inaccurate fixes*, then *Merge stationary periods*.
- **Hide inaccurate fixes.** This step drops fixes with no accuracy, accuracy
  ≤ 0, or accuracy > `accuracyLimit`. With the switch off, every fix is
  kept, and the merge treats such fixes as it does now: a fix with accuracy
  above `MAX_JOIN_ACCURACY` (100 m) or without accuracy stands alone.
- **Joining a period** replaces `STILL_GATE`. A fix joins the current period
  when all of these hold:
  - its accuracy is usable;
  - it comes at most `MAX_GAP` after the period's last fix;
  - its distance d to the period's mean satisfies d² ≤ c · (σ_fix² +
    σ_period²).

  For two fixes of equal accuracy this allows about 2.3 × the accuracy at
  α = 5 %, close to the old 2× gate.
- **Bridging one outlier.** After the periods are formed, walk them once,
  greedily, from left to right. Wherever the sequence is period A (2 or more fixes), then exactly
  one fix o, then period B (1 or more fixes), merge A + o + B into one period
  when all of these hold:
  1. **Time:** o comes at most `MAX_GAP` after A's last fix, and B's first
     fix at most `MAX_GAP` after o.
  2. **Same spot:** the difference between A's mean and B's mean is not
     significant: |m_A − m_B|² ≤ c · (σ_A² + σ_B²).
  3. **Plausible outlier:** o has a usable accuracy (otherwise it stays a
     single fix); let N = |A| + |B| + 1 be the fix count of the
     combined period, m and σ_m its mean and σ without o, and
     z² = |o − m|² / (σ_o² + σ_m²). The chance that at least one of N fixes
     strays this far by noise is p_any = 1 − (1 − exp(−z²/2))^N, a Šidák
     correction. Merge when **p_any ≥ α**.

  The longer the period, the larger the deviation an outlier may have. At
  α = 5 %, N = 2 allows z ≤ 2.7, while N = 60 allows z ≤ 3.8 against 2.45
  for one fix on its own. The merged period can bridge again with the period
  after it, so the walk continues from the merged period. The outlier counts
  as a fix of the period: it counts toward the fix count and the start and end
  time, and is kept as `outlierCount`. It takes no part in the mean or σ,
  because it was rejected as noise. When the conditions fail, o stays a single
  fix: it is a real excursion, such as moving the car a street away.
- **One cutoff.** The same α is used by the join test, the same-spot test
  and the outlier test. α and the accuracy limit are named in code
  (`DEFAULT_SIGNIFICANCE = 0.05`, `DEFAULT_ACCURACY_LIMIT = 50f`).
  `STILL_GATE` is removed. `MAX_GAP` and `MAX_JOIN_ACCURACY` stay: with a
  200 m accuracy limit, fixes between 100 and 200 m are shown but never join
  a period, which is intended (they are too vague to place a stop).
- **Code.** All the logic lives in `domain.detection`:
  - `mergeStationaryPeriods(fixes, significance)` with the bridging step;
  - `filterInaccurate(fixes, limit)`;
  - `sigmaFromAccuracy(a)`;
  - `chiSquare2Critical(alpha)`.

  `TrackPoint.Stationary` gains `outlierCount`.
- **State.** `MapFilters` gains `hideInaccurate` (default true),
  `accuracyLimit` and `significance`, kept in `SavedStateHandle` like the
  others. The Filters button label stays as defined in T10.
- **Sheet.** The new switch goes under the time range, above *Merge stationary
  periods*. An **Advanced** row collapses or expands two rows of
  `FilterChip`s, one for α and one for the accuracy limit. The tap card adds
  "· n outliers" when the count is above 0. All strings are in resources.

## Ticket

### T11: Accuracy filter and statistical merging · #30
**Blocked by:** T10 (#28), which changes the same files.
- Write the `domain.detection` statistics test-first:
  - `sigmaFromAccuracy` follows the 68 % Rayleigh rule;
  - `chiSquare2Critical(0.05)` ≈ 5.991 and (0.01) ≈ 9.210.
- Write the join test test-first:
  - a fix just inside and just outside √(c(σ₁²+σ₂²)) joins or splits;
  - α = 1 % joins more than α = 10 %;
  - the period σ is the smallest σ, not the √n-shrunk one.
- Write the bridging tests test-first:
  - A + o + B at one spot with a modest outlier merges, and the merged
    period is bridged again with a following C;
  - an outlier with z = 3.2 does not merge with N = 3 but merges with
    N = 40 (Šidák);
  - A and B at different spots never merge;
  - a gap over `MAX_GAP` around o blocks the merge;
  - two consecutive outliers do not merge;
  - the outlier is not in the mean but is in the count, the times and
    `outlierCount`;
  - walking at 1 fix per minute still merges nothing.
- Keep the T9 tests that still apply; update the ones written for the 2×
  gate.
- `filterInaccurate` tests: the boundary is inclusive at the limit; null and
  ≤ 0 are dropped.
- `MapViewModel` tests: the defaults; the pipeline order (inaccurate fixes are
  hidden before merging, so they no longer split a period); the settings
  survive a new view model on the same `SavedStateHandle`.
- Build the Filters sheet with its Advanced section, and the tap card outlier
  text.
- Docs:
  - [ui](../design/ui.md);
  - glossary: outlier, significance level, accuracy limit;
  - decisions;
  - a note in the [map explore spec](map-explore.md) that the 2× gate was
    replaced;
  - TODO: phone verification;
  - [versions](../development/versions.md).

## Done when
T11 is merged with green checks and the docs describe what was built.
