# Spec: Ground-truth labels, map dashboard controls and Timeline ease of use

**Status:** T22, T23 and T24 built (see the notes under each) · **Tickets:** T22 [#55](https://github.com/BagelOrb/dude-park/issues/55),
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
- Vehicle identities: a parking mark has no notion of which vehicle.
- Editing or deleting locs. The recorded log stays untouched; labels are a
  separate layer.

## Terms (added to the [glossary](../glossary.md))
- **Label:** a user-assigned period `[start, end)` with a label class and
  an optional note.
- **Label class:** Vehicle, Bicycle, On foot or Still (the activity classes
  without Unknown).
- **Parking mark:** a user-assigned moment and place where a vehicle was
  parked (time, lat, lon, optional note).
- **Agreement:** the share of labelled time, among the time detection gives
  a class, where detection's class equals the label's class (see T22).

## T22: Labels core
- **Storage:** two Room tables in `dudepark.db`, added in the next database
  version with an `AutoMigration` and a migration test (`docs/design/data.md`;
  never destructive):
  - `labels(id, startMillis, endMillis, labelClass, note, createdMillis,
    updatedMillis)`;
  - `parking_marks(id, timeMillis, lat, lon, note, createdMillis)`.
  The backup (T6) carries them because it copies the database. Restore
  merges them under one rule: **live labels win**. A backup label is clipped
  to the time no live label covers, and pieces shorter than the minimum are
  dropped. Parking marks merge like locs (skip exact duplicates). Restore
  clears the undo and redo stacks.
- **Invariant:** labels never overlap, and none is shorter than 10 s; a
  shorter remnant of a trim is dropped. The edit operations keep the
  invariant as pure functions in `domain.labels` (`LabelEdits`). Each takes
  the labels that are relevant to it and returns a **row diff**: inserted
  rows, deleted rows, and updated rows with their old values, with ids kept.
  The diff is the unit of storage (one transaction) and of undo (applying
  the reverse diff).
  - **Relevant labels:** the editor loads them from the DAO by time, not
    from the screen's window. It loads every label overlapping the edit's
    span widened by `detection.maxGapMinutes` on each side, so an edit at
    the edge of the visible window still sees its neighbours.
  - **Adjacent:** label B is adjacent to label A when no other label lies
    between them and the gap is at most `detection.maxGapMinutes`. The
    previous and next adjacent labels are defined this way.
  - **The operations:**
    - `assign(range, class, note?)`: the range gets that class. Overlapping
      parts of other labels are trimmed or split. Afterwards, the new label
      is joined with labels that touch it (gap 0) and have the same class
      and note.
    - `clear(range)`: the range loses its labels. Labels overlapping it are
      trimmed or split, and nothing is joined.
    - `split(label, at)`: one label becomes two at `at`, both keeping the
      class and the note, and they are never re-joined. It is refused when
      either part would be shorter than the minimum.
    - `merge(label, direction)`: the label and its previous or next adjacent
      label become one, spanning both and the gap between them. The result
      takes the class and note of the longer one.
    - `setClass(label, class)`, `setNote(label, note)`, `delete(label)`.
    - `resize(label, newStart, newEnd)`: neighbours are trimmed as in
      `assign`, then touching labels of the same class and note are joined.
  - Joining happens only inside `assign` and `resize`.
- **Undo/redo:** `LabelEditor` (in `core.labels`) applies an edit in one
  transaction and keeps an in-memory undo and redo stack of up to 50 steps
  per app session. Restore and opening or closing an import clear both
  stacks. Every edit shows a snackbar "Labelled 14:02–14:31 as
  Vehicle · Undo".
- **Repository:** `LabelRepository.observeBetween(window)`, the same
  window as locs. Parking marks get the same, with add, move, set note and
  delete.
- **Agreement (pure, `domain.labels.Agreement`):** computed over a time
  window. The detected class of a moment is the class the map draws for it:
  - **A stationary point, or a T19 pause once built:** its region class from
    T20, the same colour as its dot.
  - **A Move (T18) or a line piece:** its region class.
  - **A recording gap** (a line piece across more than `maxGapMinutes`, so
    Unknown under T20): Unknown.
  - **Time covered by no detection item** (before the first loc, after the
    last, around a lone loc): *not covered*.

  Each label is intersected with these items, and the seconds go into a 4×6
  confusion matrix: label class by detected class, plus Unknown and not
  covered. Agreement is the diagonal over the labelled seconds whose
  detected class is neither Unknown nor not covered. Unknown and not covered
  are reported separately. With no such seconds, the result is "no
  labelled time", not 0 %.
- **Export ([T14](data-export.md)):** the format goes to `formatVersion` 2
  with two optional arrays, `labels` and `parkingMarks`. Labels overlapping
  the export range are exported clipped to it; parking marks inside the
  range are exported. The reader accepts 1 and 2. An opened import shows
  the sender's labels read-only (editing is disabled while viewing, with a
  hint). While an import is open, the sliders and layer toggles change only
  the in-memory settings, as the other filters do in T14. The golden file gets a v2 twin.
  `docs/design/export-format.md` (added by T14) documents the arrays.
- **About:** Data group rows "Labels" (count, labelled hours) and "Parking
  marks".

### Built (T22)
Choices made where the text above was open:
- **Selected label** (merge, split): the label containing the selection's
  *start* (`LabelEdits.selectedLabel`). A selection over several labels acts
  on the first; one that starts in no label has none.
- **Under 10 s:** `assign` and `resize` of a shorter range are refused (no
  diff); `clear` accepts any range.
- A merge keeps the id of the longer label (the earlier on a tie).
- **Joining** reaches only the labels of the same class and note that the
  edited range overlaps or touches, never further along a chain. Assigning
  inside such a label changes nothing. `resize` joins at a touching edge only
  if that edge moved, so it doesn't undo a split at the other edge.
- While an import is open, the label editor and the parking mark writes
  refuse.
- `LabelEditor` returns the applied diff, an empty one (nothing changed, not
  on the undo stack) or null (refused). The snackbar is T23.
- Columns are snake_case like the other tables (`start_millis`, …).
- Agreement takes `DetectedSpan`s; building them from what the map draws is
  T23's job.
- Export keeps the key `fixes`; renaming it to `locs` is a separate follow-up.

## T23: Map dashboard controls
The Map gains a bottom **control bar** with four parts, all of it in
`feature.map`, with the geometry and state logic pure and tested.

- **Time scrubber:** a slim range bar over the current time range, with two
  handles for the selection and a playhead.
  - **Drag the playhead:** a cursor dot moves along the track, interpolated
    between locs, with the time shown above the bar.
  - **Play / pause:** animates the playhead at 1×, 60× (a minute per
    second) or 600×, and the camera follows the cursor with `moveCamera`
    on each frame, never queued animations.
  - **Follow live:** while tracking, the camera follows the newest loc
    until the user pans.
- **Selection:**
  - Tap a dot, a stop or a line piece to select its period (a loc: its
    moment; a stop: its period; a line piece: A's end to B's start). A Move
    from T18 selects its span.
  - Long-press and drag along the track to select a range from the nearest
    loc at the press to the nearest loc at the release. The scrubber
    handles also set or adjust the selection.
  - The selection is highlighted with a wide translucent band under the
    track for its span. The track's dots and line outside it are dimmed,
    using a `t` (time) property on the line and dot features and a
    data-driven opacity. MapLibre can't dim the basemap, so it stays as it
    is.
  - While a long-press drag selects, the map's pan and zoom gestures are
    disabled until release, so the drag doesn't pan the map.
- **Action sheet** (opens for a selection; every action is undoable through
  T22):
  - **Assign:** Vehicle, Bicycle, On foot or Still as chips, with an
    optional note.
  - **Split here:** at the selected loc if there is one, otherwise at the
    playhead. Shown only when that moment is inside a label.
  - **Merge with previous** and **Merge with next:** these act on the
    *selected label*, which is the label the selection lies inside, or the
    label block tapped on the Timeline. Each is shown only when that label
    has a previous or next adjacent label (T22).
  - **Clear label:** `clear` over the selection range.
  - **Parking mark here:** at a selected stop's mean position or a loc's
    position.
  - **Zoom to selection**, and **Show in Timeline**.
- **Layers** (toggles in the Filters sheet under *Layers*, saved as
  `map.show*` settings):
  - **Labels:** a 10 dp translucent band under the track in the label's
    class colour, at 35 % alpha, with its own legend line.
  - **Detection:** the existing dots and line.
  - **Disagreement:** labelled stretches where detection's class differs
    are outlined with a dashed 2 dp `#1f1f1f` border band, in their own line
    layer because the dash pattern is not data-driven. This is shape, not
    colour, so status colours stay reserved.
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
  log scale for `detection.significancePercent`. The map recomputes on
  release, and a new release cancels a recompute still running, and the
  agreement card shows the change: "Agreement 82 % → 88 %". *Reset
  detection* restores the defaults.
- **Navigation:** buttons for previous and next stop, previous and next
  disagreement, and previous and next label. Each one moves the playhead
  and the camera.
- **Loc inspector:** the tap card for a single loc gets an *Inspect* action.
  It shows every stored column (time with seconds, lat and lon to 6
  decimals, accuracy, altitude, speed, bearing, provider), all activity
  confidences of the matched estimate and that estimate's age, and the
  distance and time to the previous and next loc.

### Built (T23)
Choices made where the text above was open:
- **Segment boundaries** are ticks at both ends of each stop (where a neighbour
  is not across a recording gap), since T18 is not built; the Move count is the
  runs of line pieces between stops. Selecting a Move waits for T18.
- **Split here** is offered only when both parts would be at least 10 s.
- Parking pins can be tapped: the card shows the time and offers *Delete mark*.
- A disagreement that lies inside one stop is drawn as a dashed ring, a label as
  a disc wider than the stop's dot.
- The action sheet lies over the map (a map that resizes under a finger would
  shift the drag). The camera padding follows the sheet and is zero without it.
- *Show in Timeline* centres the Timeline on the selection; showing the
  selection there is T24.
- The *Advanced* chips (significance, accuracy limit) became sliders.
- After a label or parking mark edit the backup copy is refreshed once edits
  pause for `tracking.backupAfterEditSeconds` (10), unless tracking is on.
- A newer map state cancels a running recompute between locs
  (`checkCancelled`).

## T24: Timeline ease of use
These additions go on top of T17.

- **Header:**
  - a sticky day header with the date and a day summary:
    - **Detected time per class:** the region classes of the detection items
      that day, as in the Agreement definition, drawn as a thin stacked bar
      labelled with hours.
    - **Labelled time per class:** a second bar, only when the day has
      labels.
    - **Distance travelled:** the sum of the line-piece lengths that are not
      inside a stop and don't span a recording gap. This needs no T18.
    - **Number of stops.**
  - chips: *Now*, *Previous day*, *Next day* and a date picker;
  - zoom chips: 1 h, 6 h and 24 h;
  - double-tap to zoom in ×2, centred on the tap.
- **Lanes:** left to right after the time gutter:
  - **Activity:** Google's estimates, as in T17.
  - **Detection:** the Track column from T17, renamed.
  - **Labels:** user labels as solid class-coloured blocks, with the note
    as text when the block is tall enough.
  - **Speed:** a sparkline of GPS speed, or the distance between locs over
    time where the loc has no speed. It has one axis, 0 to the window's
    maximum, with the maximum printed.
  - **Gaps** in recording, longer than `detection.maxGapMinutes`, are
    hatched across all lanes.
  - **Disagreement** ticks: a small dark marker in the gutter where a label
    and detection differ. Previous and next arrows jump between them.
- **Editing on the Timeline:**
  - Long-press and drag vertically to select a time range. The handles snap
    to locs and to label and segment edges within 12 dp.
  - The selection opens the same action sheet as the Map, from a shared
    `core.labels.ui` composable.
  - A tap on a label block selects that label.
  - Drag a label's edge to resize it.
  - Note: dragging the boundary between two split parts of the same class and
    note currently merges them (`resize` shrinks one, extends the other and
    joins at the moved edge). T24 should offer a separate "move boundary"
    operation that keeps the split.
- **Linked selection:** the selected range is shared through a
  `SelectionStore` in `AppContainer`. *Show on map* and the Map's *Show in
  Timeline* open the other tab with the same selection and playhead. The
  selection survives tab switches, but not an app restart.
- **Cursor:** a horizontal cursor line follows the finger while scrubbing,
  with a readout of the time, the estimate (class and confidence), the
  detected class, the label and the speed.

### Built (T24)
Choices made where the text above was open:
- **Move boundary** (`LabelEdits.moveBoundary`): dragging an edge that two touching labels share moves both,
  whatever their classes; it is refused when a part would be under 10 s. Another edge is `resize`. Only the
  selected label's edges can be dragged, and none while an export is open.
- A drag in the time gutter scrubs the cursor, which is the shared playhead; a tap sets it too.
- The day header counts the data of the map's time range. Detected time uses the classes of the Agreement
  definition; a line piece's distance counts on the day it starts.
- A recording gap is a time with neither a loc nor an estimate.
- Snapping uses the locs, the label edges (not the one being dragged) and the edges of detected stretches.
- A tap on a loc or stop shows the T17 card, which gained *Select*.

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
  - `clear` over none, inside one label, and across several labels;
  - `split` followed by nothing: the two parts stay apart, and `split` is
    refused when a part would be under the minimum;
  - an edit at a window edge sees a neighbour outside the window;
  - `LabelEditor`: undo and redo order; the cap of 50; the transaction;
    stacks cleared by Restore and by opening an import;
  - Agreement:
    - a hand-made case with a known confusion matrix;
    - Unknown is reported separately;
    - empty labels give "no labelled time" rather than 0 %.
  - Room: a migration test from the previous version; DAO window queries.
  - Export v2: round trip; a v1 file still reads; the golden v2 file.
  - Backup and Restore: restoring merges labels and parking marks without
    duplicates; a backup label overlapping a live one is clipped (live
    wins);
  - export clips labels to the range;
  - the new database version is in the `MigrationTest` seeders;
- **T23:**
  - scrubber time ↔ x mapping and the interpolated cursor position;
  - the selection rules (loc, stop, line piece and drag range snapping);
  - the action availability rules: Split only inside a label, Merge only
    with an adjacent label;
  - next and previous navigation over stops, labels and disagreements;
  - the agreement card's values from a fake detection and label set;
  - slider mapping (linear and log) and its clamping to `defaults.json`
    ranges;
  - layer toggles stored as settings;
  - the disagreement stretches and the dimming opacity from `t`.
- **T24:**
  - day summary (time per class, distance, stops) over a day that crosses
    DST;
  - zoom chips and double-tap anchoring;
  - snapping of the range selection to locs and edges;
  - lane layout widths;
  - gap hatching intervals;
  - speed fallback from distance over time;
  - `SelectionStore` round trip between the tabs.

## Tickets
### T22: Ground-truth labels · #55
**Blocked by:** T14 (#37, approved, merging), because T22 changes its
format, reader and golden file. T21 (#53) also bumps the database version;
whichever merges second takes the next version number and adds it to the
`MigrationTest` seeders.
- Tables, migration, `domain.labels` edits, `LabelEditor`, repositories,
  agreement, export v2, About rows.
- Docs: [data](../design/data.md), `docs/design/export-format.md` (added by T14),
  glossary, decisions, TODO.

### T23: Map dashboard controls · #56
**Blocked by:** T22. The segment boundary layer and Move selection need T18
(#41); build them behind a check, or add them in T18's PR if T23 merges
first.
- Everything under *T23* above. Docs: [ui](../design/ui.md), decisions.

### T24: Timeline ease of use · #57
**Blocked by:** T22, T17 (#40) and T23. T23 creates the shared action
sheet (`core.labels.ui`) and `SelectionStore`, and T24 reuses them.
- Everything under *T24* above. Docs: [ui](../design/ui.md), decisions.

## Done when
T22–T24 are merged with green checks, the docs describe what was built,
and the owner has labelled a real day and seen its agreement number on the
phone.
