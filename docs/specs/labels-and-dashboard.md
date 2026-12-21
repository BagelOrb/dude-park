# Spec: Ground-truth labels, map dashboard controls and Timeline ease of use

**Status:** ready · **Tickets:** T22 [#55](https://github.com/BagelOrb/dude-park/issues/55),
T23 [#56](https://github.com/BagelOrb/dude-park/issues/56),
T24 [#57](https://github.com/BagelOrb/dude-park/issues/57)

## Goal
At this stage the Map and the Timeline are a **workbench** for tuning
detection, not end-user screens. The parking estimate will be built on top
of the classification later. The owner needs to:
- follow what happened over time and space;
- say what really happened (*labels*: this period was a car ride, this was
  walking, here I parked);
- see where detection disagrees with the labels, while turning the detection
  settings.

Labels are ground truth. They never change what detection computes. They are
shown next to it, counted against it, and exported with the data, so a shared
failure case carries the truth too.

## Out of scope
- Using labels to train or auto-tune the parameters (later; the agreement
  numbers are the first step).
- Vehicle identities: "Parked" is one label, with no notion of which car.
- Editing or deleting fixes. The recorded log stays untouched; labels are a
  separate layer.

## Terms (added to the [glossary](../glossary.md))
- **Label:** a user-assigned period `[start, end)` with a label class and
  an optional note.
- **Label class:** Vehicle, Bicycle, On foot or Still (the activity classes
  without Unknown).
- **Parking mark:** a user-assigned moment and place where a vehicle was
  parked (time, lat, lon, optional note).
- **Agreement:** the share of labelled time where detection's class equals
  the label's class.

## T22: Labels core
- **Storage:** two Room tables in `dudepark.db`, added in the next database
  version with an `AutoMigration` and a migration test (`docs/design/data.md`;
  never destructive):
  - `labels(id, startMillis, endMillis, labelClass, note, createdMillis,
    updatedMillis)`;
  - `parking_marks(id, timeMillis, lat, lon, note, createdMillis)`.
  The backup (T6) carries them because it copies the database, and Restore
  merges them like fixes (skip exact duplicates).
- **Invariant:** labels never overlap. The edit operations keep the invariant
  as pure functions in `domain.labels` (`LabelEdits`), each taking the
  current list and returning the new list plus an inverse for undo:
  - `assign(range, class, note?)`: the range gets that class. Overlapping
    parts of other labels are trimmed or split. Touching labels of the same
    class and note are joined.
  - `split(label, at)`: one label becomes two at `at`, both keeping the
    class.
  - `merge(a, b)`: two adjacent labels (gap ≤ `detection.maxGapMinutes`)
    become one, spanning both, with the class of the longer one.
  - `setClass(label, class)`, `setNote(label, note)`, `delete(label)`;
  - `resize(label, newStart, newEnd)`, trimming neighbours as `assign` does.
- **Undo/redo:** `LabelEditor` (in `core.labels`) applies an edit in one
  transaction and keeps an in-memory undo and redo stack of up to 50 steps
  per app session. Every edit shows a snackbar "Labelled 14:02–14:31 as
  Vehicle · Undo".
- **Repository:** `LabelRepository.observeBetween(window)`, the same
  window as fixes. Parking marks get the same, with add, move, set note and
  delete.
- **Agreement (pure, `domain.labels.Agreement`):** over a time window, for
  each label, intersect it with the detection result (a stop is Still, a
  Move or line piece has its region class from T20, a lone fix covers
  nothing). Sum the seconds into a 4×5 confusion matrix: label class by
  detected class, including Unknown. Agreement is the diagonal over the
  total labelled seconds with a detected class other than Unknown.
  Unknown time is reported separately.
- **Export ([T14](data-export.md)):** the format goes to `formatVersion` 2
  with two optional arrays, `labels` and `parkingMarks`. The reader accepts
  1 and 2. An opened import shows the sender's labels read-only (editing is
  disabled while viewing, with a hint). The golden file gets a v2 twin.
  `docs/design/export-format.md` (added by T14) documents the arrays.
- **About:** Data group rows "Labels" (count, labelled hours) and "Parking
  marks".

## T23: Map dashboard controls
The Map gains a bottom **control bar** with four parts, all of it in
`feature.map`, with the geometry and state logic pure and tested.

- **Time scrubber:** a slim range bar over the current time range, with two
  handles for the selection and a playhead.
  - **Drag the playhead:** a cursor dot moves along the track, interpolated
    between fixes, with the time shown above the bar.
  - **Play / pause:** animates the playhead at 1×, 60× (a minute per
    second) or 600×, and the camera follows the cursor.
  - **Follow live:** while tracking, the camera follows the newest fix
    until the user pans.
- **Selection:**
  - Tap a dot, a stop or a line piece to select its period (a fix: its
    moment; a stop: its period; a line piece: A's end to B's start). A Move
    from T18 selects its span.
  - Long-press and drag along the track to select a range from the nearest
    fix at the press to the nearest fix at the release. The scrubber
    handles also set or adjust the selection.
  - The selection is highlighted: a wide translucent band under the track
    for its span, and dimming of everything outside it.
- **Action sheet** (opens for a selection; every action is undoable through
  T22):
  - **Assign:** Vehicle, Bicycle, On foot or Still as chips, with an
    optional note.
  - **Split here:** at the selected fix or the playhead, when inside a
    label.
  - **Merge with previous** and **Merge with next** label.
  - **Clear label** for the selection range.
  - **Parking mark here:** at a selected stop's mean position or a fix's
    position.
  - **Zoom to selection**, and **Show in Timeline**.
- **Layers** (toggles in the Filters sheet under *Layers*, saved as
  `map.show*` settings):
  - **Labels:** a 10 dp translucent band under the track in the label's
    class colour, at 35 % alpha, with its own legend line.
  - **Detection:** the existing dots and line.
  - **Disagreement:** labelled stretches where detection's class differs
    are outlined with a dashed 2 dp `#1f1f1f` border band. This is shape,
    not colour, so status colours stay reserved.
  - **Parking marks:** a "P" pin.
  - **Segment boundaries:** a short tick across the line where segmentation
    changes Stop and Move (after T18).
- **Agreement card:** a collapsible card at the top right shows agreement %,
  labelled hours, Unknown hours, and stop and Move counts for the current
  window. It recomputes live when a filter or a detection setting changes.
  Tapping it opens the confusion matrix as a small table. That is a table,
  not a chart, because the counts are the point.
- **Live tuning:** the Filters sheet's *Advanced* section gets sliders for
  every `detection.*` setting, with min and max from `defaults.json` and a
  log scale for significance. The map recomputes on release, and the
  agreement card shows the change: "Agreement 82 % → 88 %". *Reset
  detection* restores the defaults.
- **Navigation:** buttons for previous and next stop, previous and next
  disagreement, and previous and next label. Each one moves the playhead
  and the camera.
- **Fix inspector:** the tap card for a single fix gets an *Inspect* action.
  It shows every stored column (time with seconds, lat and lon to 6
  decimals, accuracy, altitude, speed, bearing, provider), all activity
  confidences of the matched estimate and that estimate's age, and the
  distance and time to the previous and next fix.

## T24: Timeline ease of use
These additions go on top of T17.

- **Header:**
  - a sticky day header with the date and a day summary: time per class (a
    thin stacked bar, labelled with hours), distance travelled (sum of Move
    lengths) and the number of stops;
  - chips: *Now*, *Previous day*, *Next day* and a date picker;
  - zoom chips: 1 h, 6 h and 24 h;
  - double-tap to zoom in ×2, centred on the tap.
- **Lanes:** left to right after the time gutter:
  - **Activity:** Google's estimates, as in T17.
  - **Detection:** the Track column from T17, renamed.
  - **Labels:** user labels as solid class-coloured blocks, with the note
    as text when the block is tall enough.
  - **Speed:** a sparkline of GPS speed, or the distance between fixes over
    time where the fix has no speed. It has one axis, 0 to the window's
    maximum, with the maximum printed.
  - **Gaps** in recording, longer than `detection.maxGapMinutes`, are
    hatched across all lanes.
  - **Disagreement** ticks: a small dark marker in the gutter where a label
    and detection differ. Previous and next arrows jump between them.
- **Editing on the Timeline:**
  - Long-press and drag vertically to select a time range. The handles snap
    to fixes and to label and segment edges within 12 dp.
  - The selection opens the same action sheet as the Map, from a shared
    `core.labels.ui` composable.
  - A tap on a label block selects that label.
  - Drag a label's edge to resize it.
- **Linked selection:** the selected range is shared through a
  `SelectionStore` in `AppContainer`. *Show on map* and the Map's *Show in
  Timeline* open the other tab with the same selection and playhead. The
  selection survives tab switches, but not an app restart.
- **Cursor:** a horizontal cursor line follows the finger while scrubbing,
  with a readout of the time, the estimate (class and confidence), the
  detected class, the label and the speed.

## Tests (test-first, all pure where possible)
- **T22:**
  - `LabelEdits`:
    - assign over none, over one, and spanning several, trimming and
      splitting them;
    - the join of touching labels with the same class;
    - split, merge (and its refusal across a gap), resize and delete;
    - the invariant (no overlaps) as a property test over random edit
      sequences;
    - each edit's inverse restores the list.
  - `LabelEditor`: undo and redo order; the cap of 50; the transaction.
  - Agreement:
    - a hand-made case with a known confusion matrix;
    - Unknown is reported separately;
    - empty labels give "no labelled time" rather than 0 %.
  - Room: a migration test from the previous version; DAO window queries.
  - Export v2: round trip; a v1 file still reads; the golden v2 file.
  - Backup and Restore: restoring merges labels and parking marks without
    duplicates.
- **T23:**
  - scrubber time ↔ x mapping and the interpolated cursor position;
  - the selection rules (fix, stop, line piece and drag range snapping);
  - the action availability rules: Split only inside a label, Merge only
    with an adjacent label;
  - next and previous navigation over stops, labels and disagreements;
  - the agreement card's values from a fake detection and label set;
  - slider mapping (linear and log) and its clamping to `defaults.json`
    ranges;
  - layer toggles stored as settings.
- **T24:**
  - day summary (time per class, distance, stops) over a day that crosses
    DST;
  - zoom chips and double-tap anchoring;
  - snapping of the range selection to fixes and edges;
  - lane layout widths;
  - gap hatching intervals;
  - speed fallback from distance over time;
  - `SelectionStore` round trip between the tabs.

## Tickets
### T22: Ground-truth labels · #55
**Blocked by:** T21 (#53) only if both bump the database version at once.
Whichever merges second takes the next version number.
- Tables, migration, `domain.labels` edits, `LabelEditor`, repositories,
  agreement, export v2, About rows.
- Docs: [data](../design/data.md), `docs/design/export-format.md` (added by T14),
  glossary, decisions, TODO.

### T23: Map dashboard controls · #56
**Blocked by:** T22. The segment boundary layer and Move selection need T18
(#41); build them behind a check, or add them in T18's PR if T23 merges
first.
- Everything under *T23* above. Docs: [ui](../design/ui.md), decisions,
  TODO (phone verification).

### T24: Timeline ease of use · #57
**Blocked by:** T22 and T17 (#40). It shares the action sheet and
`SelectionStore` with T23. Whichever merges first creates them, and the
other reuses them.
- Everything under *T24* above. Docs: [ui](../design/ui.md), decisions,
  TODO (phone verification).

## Done when
T22–T24 are merged with green checks, the docs describe what was built,
and the owner has labelled a real day and seen its agreement number on the
phone.
