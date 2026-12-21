# Spec: Map time filter

**Status:** ready · **Ticket:** T10 [#28](https://github.com/BagelOrb/dude-park/issues/28)

## Goal
Explore mode gets a second filter: show only the data from a chosen time
range. The database grows by ~1,440 fixes a day; a time range keeps the map
readable and fast, and lets you look at one trip or one day.

## Out of scope
Time-of-day ranges (e.g. 14:00–16:00), a timeline slider or playback,
saving the range across app restarts (comes with preferences).

## User stories
1. In **Filters** I pick a time range: **Today**, **Last 24 hours**,
   **Last 7 days**, **All** or **Custom…**. The default is **Last 24 hours**.
2. **Custom…** opens a date-range picker; I pick a first and last day and the
   map shows those whole days.
3. The **Filters** button shows the chosen range (e.g. `Filters · Last 24 h`,
   `Filters · 3–5 Dec`), so I always know what I'm looking at.
4. When the range changes, the camera fits the points in the new range.
5. When the range holds no fixes but the log does, the map says so ("No
   fixes in this time range") and the camera stays where it is; the
   empty-log message stays for an empty log (`observeCount() == 0`).

## Behaviour details
- **Windows.** Each choice becomes a window `[from, to)` in epoch millis,
  computed from a `java.time.Clock` and the device time zone:
  - Today: from the start of today (local midnight), open end;
  - Last 24 hours: from now − 24 h, open end;
  - Last 7 days: from the start of the day 6 days ago (7 calendar days
    including today), open end;
  - All: no bounds;
  - Custom: from the start of the first day to the start of the day after
    the last day (both local). The stored choice is the two dates
    (`LocalDate`), not millis, so it means the same days after a time-zone
    change.
  An open end means new fixes keep appearing while the map is open. The
  start of a relative window is computed when the filter is chosen or the map
  screen starts collecting; it is not re-computed every minute.
- **Pure model.** `feature.map.TimeFilter` (sealed: `Today`,
  `Last24Hours`, `Last7Days`, `All`, `Custom(first: LocalDate, last:
  LocalDate)`) with `window(clock: Clock): TimeWindow`, where `TimeWindow`
  is `(fromMillis: Long?, toMillis: Long?)` in `core.model`. Custom
  requires `first <= last`.
- **Query in the database.** `LocationFixDao.observeBetween(from, to)` and
  the repository method of the same name select only the window's rows (by
  `time_millis`, ordered as `observeAll`); null bounds are passed as
  `Long.MIN_VALUE` / `Long.MAX_VALUE`. Activity estimates are read from
  `from − MAX_ESTIMATE_AGE` on (2 min, `ActivityEstimateMatching.kt`), so
  the first fix still gets its estimate.
- **Order with the other filter.** The time window is applied first, then
  *Merge stationary periods*; a stationary period crossing the window start
  is cut at the start.
- **State.** `MapFilters` gets `time: TimeFilter`. `MapViewModel` keeps it in
  `SavedStateHandle` (preset name plus the two custom dates as epoch days),
  so it survives rotation. The view model (and its `factory`) takes a
  `Clock` (default `Clock.systemDefaultZone()`) so tests are deterministic;
  the window is re-queried with `flatMapLatest`.
- **Sheet.** The Filters sheet gets a **Time range** section above the
  switch: one Material 3 `FilterChip` per choice in a `FlowRow`, the chosen
  one selected. **Custom…** opens a Material 3 `DateRangePicker` in a
  `DatePickerDialog`; confirming with both days set selects Custom, cancelling
  keeps the previous choice. Days after today cannot be picked
  (`SelectableDates`). The picker's millis are UTC midnights: convert them to
  `LocalDate` with UTC, and compare with today in the device zone.
- **Button label.** `Filters · <range>`: the presets' short names
  (`Today`, `Last 24 h`, `Last 7 days`, `All`); Custom as a localized short
  date range (one date when first == last). Strings in resources.
- **Camera.** Fit the points again when the time filter changes (not when a
  new fix arrives, and not when only the stationary switch changes): key the
  "camera placed" flag on `filters.time` and fit to the first features
  emitted for the new window, never the previous window's features.

## Ticket

### T10: Map time filter · #28
- `TimeWindow` in `core.model`; `TimeFilter.window`, built test-first with a
  fixed `Clock` and zone. Tests: every preset's bounds; Today and Last 7 days
  across a DST change (start is local midnight, not now − n × 24 h); Custom
  one day and several days; Custom rejects `first > last`.
- `LocationFixDao.observeBetween` / `ActivityEstimateDao.observeBetween` and
  repositories. Room tests (Robolectric, in-memory): bounds are
  inclusive–exclusive; null bounds return everything; order; an estimate
  1 minute before `from` is returned for the map, one 3 minutes before is
  not.
- `MapViewModel`: tests with fake repositories and a fixed clock: default is
  Last 24 hours; choosing a range re-queries with the new window; the choice
  survives a new view model on the same `SavedStateHandle` (preset and
  custom); merge-stationary still applies inside the window.
- Missing test from the #27 review: 8 fixes one minute apart at one spot
  merge into one period of 8 (catches measuring the gap from the period's
  first fix).
- Filters sheet section, button label, date-range dialog, empty-range
  message, camera refit.
- Docs: [ui](../design/ui.md), glossary (time filter), decisions, TODO
  (phone verification), [versions](../development/versions.md).

## Done when
T10 is merged with green checks and the docs describe what was built.
