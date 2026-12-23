# User interface

Jetpack Compose with Material 3 (`DudeParkTheme`, dynamic colour on Android 12+).
See the [spec](../specs/tabs-and-accuracy.md).

## Layout: bottom tabs
A Material 3 `NavigationBar` in a `Scaffold` (in `app`: `AppNavigation`, with its `BottomBar`) is
always at the bottom, with four tabs: **Status**, **Map**, **Timeline**,
**Account** (Material Symbols outlined icons `ic_tab_status`, `ic_tab_map`,
`ic_tab_timeline`, `ic_tab_account`, Apache 2.0, copied in as vector drawables). Each tab is a
nested navigation graph with its own back stack; switching tabs keeps the
state of the one you leave (`saveState`/`restoreState`), and tapping the
selected tab pops it to its root. The pure tab model (`AppTab`,
`tabForRoute`) decides which tab is highlighted: the GPS check counts as
Status, About as Account. Back from any tab other than Status goes to
Status; back from Status leaves the app. The screen content ends above the bar (the map's attribution
stays visible); each screen handles the status bar inset itself.

## Status (`TrackingScreen` + `TrackingViewModel`)
Kept compact, with no explanatory text and no restated setting values: whether
tracking is on, a Start/Stop button, the number of stored locs, the latest loc
(time and accuracy; coordinates are on the GPS check screen), the latest
**activity estimate** (most likely type and confidence, e.g. "Walking (80%)";
no line when there is none) and a **GPS check** button that opens the screen
below. Messages appear only when something needs action: precise location
denied or only approximate, location switched off in the system (re-checked
each time the screen resumes), tracking stopped by itself, the activity
recognition permission missing, or, once precise location is allowed, a hint
that background location or notifications aren't, with an **Open app settings** button. Start asks for fine + coarse location and, on
Android 13+, notifications, and on Android 10+ activity recognition (optional:
tracking starts without it). The tracking notification has a title and a Stop
action; tapping it brings the app forward, as its launcher icon does. Swiped
away while tracking, it comes back. If tracking couldn't resume after Android
ended the app, another notification says so.

## Map (`MapScreen` + `MapViewModel`)
The map is in **explore mode** (the only mode, so no mode switcher; see the
[spec](../specs/map-explore.md)). A **Filters** button at the top left opens a
Material 3 bottom sheet with the time range, the filter switches,
the layers and the detection sliders. The button shows the time range: `Filters · Last 24 h`,
`Filters · Today`, `Filters · Last 7 days`, `Filters · All` or
`Filters · 3–5 Dec` (a localized short date range, one date for one day).
**Time range** ([spec](../specs/map-time-filter.md)) is a row of
`FilterChip`s: Today, Last 24 hours (default), Last 7 days, All, Custom…
Custom… opens a Material 3 date-range picker (first and last day; days after
today can't be picked; both days needed to confirm; cancelling keeps the
previous choice) and the map then shows those whole local days. The window is
cut in the database and applied before merging; its end is open, so new locs
appear while the map is open. The Map and the Timeline share one analysis, so
where *Today* or *Last 24 hours* start is taken again when the range changes,
or when you come back after both tabs have been left. When the camera has fitted, changing the time
range or opening or closing an export fits it again to the new window's points; a new loc or the stationary
switch doesn't. A range without locs shows "No locs in this time range" and
leaves the camera where it is; "No locs recorded yet." stays for an empty log.
The switch **Hide inaccurate locs** (on by default, under the time range)
doesn't show locs with no accuracy or worse than the accuracy limit (default 50 m).
With merging on they still count as evidence when stops are bridged
([spec](../specs/track-segmentation.md)). Switching it is a detection change.
The third filter is the switch **Merge stationary periods**, on by
default. With it on,
`mergeStationaryPeriods` segments the locs into stops and moves (the most likely explanation of the track,
[spec](../specs/track-segmentation.md)) and turns each stop into one
stationary point: a larger dot (10 px against 6 px) at the weighted mean position, with an accuracy circle of the period's
combined accuracy: the 68 % radius of σ_period, which shrinks as the stop gets
more locs spread over more time (`StillPeriod`, [spec](../specs/still-period-gaps.md)).
The locs of a move stay single dots, in the move's activity class. Stops at one spot are bridged across gaps of up to 30 minutes when no loc and
no moving activity estimate in the gap shows movement (`bridgePeriods`). The
pipeline is time window, then merging (it sees the hidden inaccurate locs as
evidence), then hiding for the display. Its tap card shows start and end time, the number of merged
locs (with "· n outliers" when it bridged any), the accuracy and the activity
estimate at the start. Below the switches are the *Layers* and, behind an **Advanced** row, a slider
for every detection setting (see *Dashboard controls*). The sheet's choices are settings (`map.*`, `detection.*`),
so they survive an app restart. The tap card sits
below the Filters button in the same column, so they never overlap, and both stay
clear of the attribution at the bottom and the compass at the right.
MapLibre `MapView` in an `AndroidView`, OpenFreeMap liberty style,
attribution and logo kept visible. With the filter off, all stored locs are dots joined by a
line in time order; with it on the line joins the track points. The line is coloured by activity (below). The camera fits all locs once when data first
arrives (locs within about 100 m of each other: street-level zoom on their
middle instead of an extreme fit); after that, new locs only update the data,
so panning isn't undone (see *Camera* below). Each loc with a known, positive accuracy also gets a
shaded accuracy circle: a geodesic ring of 64 points (`accuracyCircle`,
pure) in a `FillLayer` below the line and dots, neutral grey at 15 % opacity with
a thin outline (colour on the map means only activity); overlapping circles darken where many locs agree. Android
reports one accuracy radius (68 % confidence), so it is a circle, not an
ellipse. The camera fit ignores the circles. Tapping a dot (24 dp tolerance) shows a card with its
time, accuracy, the activity class (Unknown without an estimate) and the activity estimate that belongs to the loc (if any); it
sits at the top, so it never covers the attribution at the bottom. The compass
margin follows the status bar inset (the map is edge-to-edge at the top; the
bottom bar covers the navigation bar). With no locs the map shows the default
view (the Netherlands) and a card "No locs recorded yet."

**Camera** (`MapCamera`). Every move is instant. A time range of a log not fitted yet is fitted first; on top of that, one of
these moves the camera, the first that applies:
1. a request: *Show on map* from the Timeline (a place at street zoom; a selection's track, else the playhead), *Zoom to
   selection* (the same) and previous/next (the playhead, zoom kept). It waits until the Map shows the chosen time range; one
   with something to show stops playback and *Follow*, one without is dropped;
2. playback: centred on the cursor dot;
3. follow live, while tracking and not turned off: centred on the newest loc, zoom kept (also right after a fit).

A finger on the map, a tap that selects and a long-press drag turn *Follow* off. Returning to the tab or rotating keeps the
camera, the tap card, the tapped parking mark or park pin and the Filters sheet (not after the app was killed).

### Overlays ([spec](../specs/park-pins.md#map-overlays))
Two chips under the *Filters* button switch the two overlays, each by itself; both are settings, so they are remembered.
- **Park pins** (`map.showParkPins`): a drop in the colour and with the logo chosen for its transport in Account › Settings ›
  Park pins (default: a blue car, a green bicycle), its tip on the place. Pins are over the track, of any age, whatever the time range,
  and wait for no analysis (`MapViewModel.overlays`). A tap on it (8 dp around, not under the
  tip, where the stop is) opens a card with the time and *Delete pin*; the snackbar has *Undo*.
  An opened export has no pins, so the chip is gone then. `ParkPinLayer` draws one image per look and each pin names its image. The logos are
  Material icons (`ic_pin_*`, Apache 2.0, copied in as vector drawables).
- **Raw data** (`map.showRawData`): everything below, chosen further by the layers in *Filters*. Off hides all of it, with the legend, the agreement
  card, the control bar and the action sheet, and a long press selects nothing. The selection is kept (a tap doesn't clear it), for the Timeline and for when it is
  switched on again. *Show on map* from the Timeline still moves the camera, but doesn't switch the overlay on. An export opens with it on, whatever its settings say.

**Activity colours** ([spec](../specs/timeline-and-activity-colors.md)).
Each dot is filled with the colour of its activity class (`core.model.ActivityClass`,
`ActivityColors`; light and dark values pinned by `ActivityColorsTest`):
Vehicle blue, On foot orange, Bicycle aqua, Still grey, Unknown white with a
1.5 dp grey ring in place of every other ring. A coloured dot has a 1 dp outline
(`#1f1f1f` at 70 % alpha in the light palette the map uses; white in the dark one) and, outside it, a 2 dp
surface ring; the ring is a second circle layer below the dots. The colours
reach the layer as per-feature properties (`fill`, `ring`, `ringWidth`, `surface`,
`haloRadius`), so one layer styles all dots. The map always uses the
light-mode colours, outline and surface ring, because the OpenFreeMap liberty
basemap is light in both app themes (the dark palette stays in `ActivityColors`
for the Timeline). The class of a single loc is the class of its matched
estimate, Unknown when none matches; a stationary point is coloured by
`intervalClass` over its whole period, so a stray first estimate doesn't decide
it. The tap card's "Class: …" line shows the same class as the dot. Colour is never the
only cue: the tap card has a "Class: …" line and the map carries a legend (below).

**Legend overlay** (`MapLegend`). A compact card in the map's bottom-left corner, 64 dp above the map's bottom edge so it clears the
logo and attribution button, and at the opposite side and end of the screen from the Filters column, the tap card and the compass.
Collapsed it is a small "Legend" chip; expanded it lists the five classes (`ActivitySwatch`, the same swatch as the dots, plus the
name) and the two line styles of the track (a solid line in a class colour, and a dashed grey line for Unknown or a gap), from the pure
`legendClasses()` and `legendLines()`. Tapping the card toggles it (it consumes the tap, so the map doesn't see it). The state is the
setting `map.showLegend` (default on, so it survives a restart and can be changed in Account › Settings); `MapViewModel.setShowLegend`
writes it. Always the light palette on a translucent white card, like the dots. The Filters sheet no longer has a legend.

**Coloured track and regions** (`buildMapFeatures` and `MapLibreAdapter`). A region takes the class
that occurs most in it by estimate time, Unknown never voting (`intervalClass` with `exclude = {Unknown}`;
Still counts). A stationary point's class uses this rule, so a stop of Still and Unknown estimates is
Still. The line is one `LinePiece` between each two successive visible points (hidden inaccurate locs
are not endpoints, so there are points − 1 pieces): its class is that of the interval from the first
point's end to the second's start; an empty interval takes the class of the estimate matched to the
second point; a piece across more than `detection.maxGapMinutes` is Unknown. A Move of the
[segmentation](../specs/track-segmentation.md) is a region too: its locs and the pieces within its span take
the class that occurs most over it. Locs in no stop or move keep their matched estimate's class. The source has one feature per piece with `class` and `color` properties. Four
layers split on `class`: a 5 dp casing (`#1f1f1f` at 70 %) under a 3 dp line, for solid pieces with round
caps and joins, and the same pair for Unknown pieces with a dash pattern (dash lengths are in line
widths: 6 dp on, 6 dp off) and butt caps. The dashed casing is dashed too, so the gaps show the basemap.
Unknown pieces are grey `#8a8a8a` and dashed, Still pieces solid grey.

### Dashboard controls ([spec](../specs/labels-and-dashboard.md))
The screen is the map with the **control bar** under it. While something is selected the **action sheet**
lies over the bottom of the map (the legend hides), so the map never changes size. The sheet covers at most
half the map and scrolls inside; where there is room it stops above the attribution. While it is open the
camera centres in the part above it, and a tapped place under the sheet or the tap card moves clear of both.
The geometry and state rules are pure functions in `feature.map`; `MapViewModel` holds the state, and
the selection and playhead live in `core.selection.SelectionStore`, shared with the Timeline.

- **Control bar:** play or pause, the speed (1×, 60×, 600×; tap to cycle), *Follow* (only while
  tracking after you panned away), previous and next *Stop*, *Differs* (disagreement) and *Label*,
  the playhead's time, and the scrubber. A touch on the scrubber's bar drags the playhead, a touch on
  one of the two handles under it sets the selection. Playback moves the camera with the cursor dot,
  one `moveCamera` per frame.
- **Selecting:** tap a dot (loc: its moment; stop: its period) or a line piece (within a move: the
  move's whole span; else the first point's end to the second's start). Long-press on the track and drag selects from the loc nearest the press to
  the one nearest the release; the map's gestures are off until the finger lifts. A tap on nothing
  clears. While the selection is a loc or a stop its tap card shows, also when it was made on the Timeline; another selection
  (dragged, or with the handles) closes it, and so does its dot changing kind or disappearing (the newest loc absorbed into a
  stop, merging or *Hide inaccurate locs* switched). The selection has a wide translucent band under the track, and dots and line outside it are
  dimmed by their `t`/`tEnd` properties (seconds from the first point).
- **Action sheet** (`core.labels.ui.SelectionActionSheet`): assign Vehicle, Bicycle, On foot or Still
  with an optional note; *Split here* (the selected loc, else the playhead); *Merge with previous/next*;
  *Clear label*; *Parking mark here*; *Zoom to selection*; *Show in Timeline* (the Timeline shows the
  selection). An edit shows only when it would do something. Every edit shows a
  snackbar with *Undo*. While an export is open the sheet says editing is off.
- **Layers:** Labels (10 dp band at 35 % in the class colour), Detection (dots, line, accuracy
  circles), Disagreements (dashed `#1f1f1f` outline around the stretch; a dashed ring when it lies in
  one stop), Parking marks ("P" pin; tap it for its time and *Delete mark*). A label or selection inside one stop is
  a disc wider than the stop's dot (18 and 24 px radius), so it shows around it. Segment boundaries (a tick
  across the line where a stop and a move meet, moved 17 px off the stop's dot; hidden with the Detection
  layer). The legend explains the label band and the disagreement outline.
- **Agreement card** (top right, left of the compass): "Agreement 82 %" or "No labelled time", after a
  detection change (a tuning slider or *Hide inaccurate locs*) "82 % → 88 %"; expanded, labelled and Unknown hours and stop and Move counts. A tap
  opens the confusion matrix in minutes.
- **Tuning:** the *Advanced* sliders take their ranges from `defaults.json`
  (`detection.significancePercent` on a log scale). The map recomputes on release, and a newer value
  cancels a recompute still running. *Reset detection* restores the defaults.
- **Inspect:** the tap card of a single loc opens every stored column, the matched activity estimate
  with its age, and the distance and time to the previous and next loc.

## Timeline (`feature.timeline`)
The third tab ([colours and Timeline](../specs/timeline-and-activity-colors.md),
[labels and dashboard](../specs/labels-and-dashboard.md)) draws what happened along the long axis: time runs top to bottom,
newest at the top. Above the lanes:
- the time-range chips of the map's Filters sheet (`TimeRangeChips`, the shared `map.timeRange` setting, so
  the two tabs always show the same range; the chip changes together with its data; one scrolling row), the five-class legend and a note when activity
  recognition isn't allowed;
- the **day header** of the day at the top edge, always the same height (one line each and both bars, so
  scrolling across days doesn't resize the lanes): date, number of stops, distance, a thin stacked bar of the
  detected time per class with the hours under it and the same for labelled time.
  It counts the data of the time range, so a day the range cuts is counted in part;
- one scrolling row of chips: *Now*, previous and next day, *Date…* (only days with data), 1 h / 6 h / 24 h,
  and jumps to the newer and older disagreement;
- the lane headings.

On a short screen (landscape) everything above the lane headings scrolls, so the lanes keep 240 dp, or
70 % of the screen when it is shorter than that allows.

**Lanes** (one `Canvas`, after a 48 dp *time gutter* with ticks and a dated rule at each local midnight, so
DST days are 23 or 25 hours):
- **Activity (Google):** one stacked bar per estimate, classes in the fixed order Vehicle, Bicycle, On foot,
  Still, Unknown, normalised to the lane's width with a 2 px surface gap, cut at
  `detection.estimateMaxAgeMinutes`; Unknown is a surface fill with a grey outline and 45° hatch;
- **Detected** (24 dp): stops as a grey band, moves as a thin spine in their class colour, locs as thin
  ticks in their class colour (a move's locs in the move's; a hollow ring when Unknown), from the same analysed track as the map, so with
  its merge and hide-inaccurate settings; a stop has the same class as on the map, Unknown never voting;
- **Labels:** solid class-coloured blocks with the class name and note when tall enough; the selected label
  has a thick outline;
- **Speed** (56 dp): GPS speed, else distance over time between locs, from 0 to the range's maximum, which
  is printed; broken across recording gaps, and thinned to the fastest point per pixel row.

Recording gaps (nothing recorded for more than `detection.maxGapMinutes`) are hatched across the lanes.
A dark mark at the gutter's edge shows each disagreement.

**Gestures:**
- dragging scrolls; pinch zooms from 10 minutes to 24 hours per screen height around the fingers, and a
  double tap zooms in ×2 around the tap. The top is clamped to `[oldest data + one screen, now]`, but never
  above the end of the data's first day, so that day can always be shown. A view at the top follows "now",
  which moves once a minute and on new data, never while a finger is on the lanes. Zoom and scroll live in
  `TimelineViewModel`;
- a drag in the gutter scrubs the **cursor** (the shared playhead): a line across the lanes and a card with
  the time, Google's estimate, the detected class, the label and the speed;
- long-press and drag selects a time range; the ends snap within 12 dp to locs, label edges and the edges of
  detected stretches, and can be dragged afterwards;
- in the Labels lane, dragging an edge of the **selected** label resizes it. Dragging the edge it shares
  with another label moves the boundary: both follow and stay two labels. No edge can be dragged while
  viewing an export;
- a tap on a label block selects that label. Any other tap clears the selection, sets the cursor and shows
  the card: every confidence of the estimate there, the loc or stop within 24 dp, *Show on map* (selects it
  and centres the map there) and *Select* (opens the sheet for it, so a parking mark can be added).

A selection opens the Map's action sheet (`core.labels.ui.SelectionActionSheet`, at most 45 % of the lanes,
over them) with *Zoom to selection* and *Show on map* in place of *Show in Timeline*, and each edit shows the
same *Undo* snackbar. The selection and playhead are `core.selection.SelectionStore`, so both tabs show the
same ones: *Show in Timeline* brings the selection on screen (zooming out if it doesn't fit), *Show on map*
moves the camera to it.

- **Drawing:** only what is in the visible span, found by binary search; no chart library. Its
  `contentDescription` is "Timeline 14:00–16:00, mostly Vehicle", or "… no activity data".
- **Empty:** "No activity estimates in this time range" when there are no estimates, locs or labels.
- **Data:** the `DataSource`: the user's own log and labels, or an opened export with the import
  banner on top (the sheet then says editing is off), exactly as on the map.

## Account (`feature.account`)
The tab opens the **Account menu** (`AccountMenuScreen`): a list of entries,
each opening a sub-screen one level deeper than the tabs. Entries are added
only when what they open is built; today there are three (Settings, Data, About):

- **Settings** (`SettingsScreen` + `SettingsViewModel`, above About): every
  setting of `defaults.json` in the sections Tracking, Map and Detection
  (advanced, collapsed). A row shows the title, a one-line summary, the value
  with its unit and a dot when it differs from the default; numbers and dates
  open a dialog with the range and *Reset to default*, booleans are switches,
  enums a single-choice dialog. The overflow menu has *Reset all*, *Save to
  file…* and *Load from file…*. See [settings](settings.md).
- **Data** (`DataScreen` + `DataViewModel`, between Settings and About; [spec](../specs/data-export.md)): three entries and the
  messages under them.
  - **Export…** opens a dialog: the range as chips with the same choices as the map's time filter (Today, Last 24 hours, Last 7
    days, All, Custom… with the same date-range picker), the map's current choice preselected; the number of locs and activity
    estimates the file will hold; the warning that the file contains the location history and the settings; then **Share** (writes
    the file to the cache and opens the Android share sheet through a `FileProvider`) or **Save…** (a `CreateDocument` picker
    named `dudepark-export-<first day>_<last day>.json` (local days; an open start is my oldest loc, an open end today)) or Cancel. The work runs off the main thread and streams. A snackbar says
    when saving worked or failed.
  - **Open export…** (`OpenDocument`) opens a file someone else exported (see *Viewing an export* below); a refused file shows
    why in red under the entries (not an export, newer format, damaged, could not be read) and changes nothing.
  - **Restore from backup** (moved here from About): opens the system file picker (starting in `Documents/DudePark/`); afterwards
    a message says e.g. "Restored 120 locs and 40 activity estimates (15 already present)", or why the file was refused (newer
    database version, not a Dude Park backup). If the backup carries settings, a fresh install (no override outside `map.*`) gets
    them applied; otherwise a dialog asks *Replace* / *Keep mine* ("saved <date>"). A backup without usable settings says so.
  - While an export is open, a first row says "Viewing <file>" with **Close export**.
- **About** (`AboutScreen` + `AboutViewModel`): a plain overview of
  `label   value` rows in four groups, with no explanatory text. **App**:
  version name and code, commit, database version, settings version, install
  ID (first 8 characters). **Environment**: device model, Android version
  (API level), Google Play services version, activity recognition
  (`available`, `no-play-services` or `not-granted`), MapLibre version, map
  tiles host. **Permissions**: location (precise / approximate / denied),
  background location, notifications, physical activity. **Data**: locs,
  activity estimates, oldest loc date, database size, last backup (or
  "never"), imported file (the name of the export being viewed, or "none"), Labels (count and labelled hours) and Parking marks (count). A value that can't be read shows "—". The pure `AboutRows`
  builder turns `AboutData` into the rows; values are selectable and *Copy
  all* in the top bar copies every row as plain text. Values that aren't
  observed (permissions, Play services, database size, last backup) are
  re-read when the screen resumes; the imported file follows the open export.
  About has no buttons: *Restore from backup* is in Account › Data.

### Viewing an export
While an opened export is the data source (`DataSource`, [data](data.md)), the **Map** tab shows the export's locs and estimates
instead of your own, under a **banner** at the top: "Viewing <file name> · <model> · <range> · Close" (the range in the sender's
zone, from–to to the minute, `…` for an open end, "all" without bounds). The banner's ⋮ menu has a **Use my settings** switch:
off (the default) runs the detection with the sender's settings from the file, so their result is reproduced; on, with a snapshot
of yours (a file whose settings can't be read starts on yours, with the switch disabled). The map's time range is *all* while
viewing, because the export already is the sender's range. The Status tab and recording are not affected: tracking keeps writing to
your own database. Changes in the Filters sheet change the in-memory copy only: nothing is written to `settings.json`. Opening a
file (from Account › Data, or from another app) switches to the Map tab. **Close** deletes the import and goes back to your data;
an open export does not survive a cold start. The Timeline tab gets the same banner
(`AppTab.showsImportedData`). The compass keeps the status-bar offset it has without the banner.

## GPS check screen (opened from Status)

One Compose screen (`GpsCheckScreen`, state from `GpsCheckViewModel`) with:

- a status line: waiting for permission, approximate-only or denied
  permission, GPS off, searching, loc received, no loc, or search timeout
  (`tracking.gpsSearchTimeoutSeconds`)
- latitude and longitude, 6 decimals (about 0.1 m resolution)
- the loc's accuracy, age and provider, so a stale or rough loc is obvious
- a **Refresh** button (disabled while searching)

The screen asks for fine + coarse location on start and whenever Refresh finds
permission missing. It shows the last known loc while it searches for a new
one. Material 3 theme with dynamic colour on Android 12+ (`DudeParkTheme`).
