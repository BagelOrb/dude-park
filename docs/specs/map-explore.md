# Spec: Map explore mode and the stationary filter

**Status:** planned · **Ticket:** T9 [#24](https://github.com/BagelOrb/dude-park/issues/24)

## Goal
The map gets its first operating mode, **explore**: view any data in the
database through filters. The first filter merges periods of standing still
into one point, so the map shows movement instead of a cloud of dots
where the phone lay still.

## Map modes
The map will have three modes. Only explore is built now; the others need
vehicle detection first (see the [brainstorm](../product/brainstorm.md)).

| Mode | Shows | Status |
|------|-------|--------|
| Default | Parking locations of the current vehicles | later |
| Candidates | Parking candidates that the default filters rejected | later |
| Explore | Any data in the database, through filters on transport and activity patterns | **T9** |

While explore is the only mode, the map has no mode switcher; it appears
when the second mode is built.

## Out of scope
Default and candidates modes, other filters, saving filter settings across
app restarts (comes with preferences), activity estimates as a stillness
signal.

## User stories
1. On the map I can open **Filters** and switch **Merge stationary periods**
   on or off. It is on by default.
2. With the filter on, a period where I stood still is one point at the
   averaged position, with the time the period started. Tapping it shows the
   start and end time, how many fixes it merges, the combined accuracy and the
   activity estimate at its start.
3. With the filter off, every fix is shown as before.

## Behaviour details
- **Stationary period:** walk the fixes in time order. A fix joins the
  current period when it has an accuracy and its distance to the period's
  mean position is at most its own accuracy (Android's accuracy is the
  68 % radius, about one standard deviation). Otherwise the period ends and
  the fix starts a new one. A fix without accuracy never joins a period and
  stands alone.
- **Stationary point:** a period with 2 or more fixes becomes one point:
  - position: the inverse-variance weighted mean (weight 1/accuracy²), also
    used as the running mean while the period grows;
  - time: the first fix's time; also kept: end time (last fix) and fix count;
  - accuracy: 1/√(Σ 1/accuracy²), drawn as its accuracy circle.
  A period of 1 fix stays a normal fix.
- **Filter as code:** a pure function in `domain.detection`
  (`mergeStationaryPeriods(fixes): List<TrackPoint>`), where a `TrackPoint`
  is either a single fix or a stationary point. `buildMapFeatures` takes
  track points; the line joins them in time order.
- **Map:** stationary points are drawn as a larger dot with a white ring;
  the camera fits all points. The filter state lives in `MapViewModel`
  (kept across rotation with `SavedStateHandle`). **Filters** is a button at
  the top of the map that opens a Material 3 bottom sheet with the switch.

## Ticket

### T9: Explore mode with a stationary filter · #24
**Blocked by:** T7 (#20) and T8 (#23), which change the map screen.
- `domain.detection.mergeStationaryPeriods` + `TrackPoint`, built
  test-first. Tests: empty; one fix; two close fixes merge with the weighted
  mean and the first time; a fix farther than its accuracy ends the period;
  a fix without accuracy splits periods; walking (steadily moving fixes)
  merges nothing; result stays in time order; combined accuracy.
- `buildMapFeatures` on track points; `MapViewModel` filter state with tests
  (on by default, toggling re-emits features); Filters button and bottom
  sheet; tap card for stationary points.
- Docs: [ui](../design/ui.md), [architecture](../design/architecture.md)
  (`domain.detection` in use), glossary (stationary period, stationary point,
  track point, explore mode), decisions, TODO.

## Done when
T9 is merged with green checks and the docs describe what was built.
