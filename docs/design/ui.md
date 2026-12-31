# User interface

Jetpack Compose with Material 3 (`DudeParkTheme`, dynamic colour on Android 12+).
The reasoning is in the [spec](../specs/spot-first-ui.md).

## Layout: where it is parked first
There are no tabs but one stack: **Home** at the bottom, and on top of it what one digs into. Back goes up one level.

Which screen, mode or dialog leads to which, and by what, is in [Navigation](navigation.md).

Every screen but Home is in a `SubScreen`: a top bar with the title and the way back. `Routes` names the destinations, the three
graphs in `app` link them.

## Home (`HomeScreen` + `HomeViewModel`)
A map over the whole screen with a sheet over its bottom, and Settings at the top right, with the history beside it only while there is nothing to show. Always my own data, also while an
export is open. The sheet has one of these (`HomeMode`):
- **the answer:** the icon and name of a tracked vehicle, or of a **guess** with a question mark (*Car?*), its number plate if entered, and since when it is there or when it left;
  how far that is and **Navigate** (a `geo:` link to any maps app); for what left *Mark as parked* instead, as nothing is there to go to. Chips choose between the tracked vehicles, each where
  it is or was last, in the order they were added: the newest last, and what else is shown before them. The shown one is scrolled into view. Home opens with what was parked last. After them comes a **+** (add a vehicle), also after a single one, which scrolls along with them; `pins.showGuesses` adds the newest guess of each transport.
  One without any parking, as when its only pin was deleted in the raw data, isn't there; pointing out a place puts it back when it is the only one, and *Swap vehicle* at another parking offers it. When there is nothing at all, as at the first open,
  Home offers *Add vehicle* and *Start tracking* (*Set location* when that runs already). After [damage](data.md#a-damaged-database) it instead says so there, with
  the time of the last backup copy, up to when it has the location history if that is earlier, and *Restore from backup* (`DamageNotice`); without a known copy, or with something parked, that is a banner above
  the map. *Choose backup file…* when no copy is known or one can't be read; what is back by then is said instead of the damage. ✕ dismisses it, with *Undo*;
- **the details** (drag the sheet up or tap its handle, a chip or a pin on the map): below the answer all of the [parking details](#parking-details-parkingscreen--parkingviewmodel),
  next to *Navigate* the icon to [share](#share-sharebutton) where it is, and on the map above it the whole last trip. Lowering the sheet, the same way, or back goes to the answer, where the map shows the parking close by. So
  opening the app tells where it is, and choosing a vehicle tells all about it, without another screen;
- **change location** (*Change location* in the [menu](#vehicle-menu-vehiclemenubutton) beside the name, *Set location* when nothing is known yet): the map has the
  [location chooser](#location-chooser-locationchooser), which begins close up where it is parked. The chips with the `+`, *Settings* and the banner are away meanwhile. Below the map are *Set here*, *Cancel* and the detected
  places. *Set here* takes the picked place with its time; else the point under the pin, where what is still there keeps its parking and what has
  left, or a first vehicle, is parked now. Either way the answer follows, with the new place close by on the map and *Undo* in the snackbar. *Cancel* and back lead to where one came from; back first folds an open list. The pins of the vehicles
  are there to tap too: the one it is about does what *Cancel* does, and another one of its transport is swapped with it as by *Swap vehicle*, with *Undo*,
  after which the sheet is still about the vehicle one came for.

**My location** (`MyLocationButton` + `MyLocationViewModel`): on every map, the raw data's too, a circled dot at the bottom right, above a raised
sheet, brings the map to the phone. It zooms in to street level when the map is further out; in a
[location chooser](#location-chooser-locationchooser) it keeps the zoom. It goes to the newest loc there is at once and to a new one as soon as GPS has it, for at most
`tracking.gpsSearchTimeoutSeconds`; the dot is missing from the circle meanwhile. Dragging the map, leaving it or going to something else on it
(a vehicle, the details, playback, another time range) ends the search, so a late loc never moves a pin that was just put right. A map that had no place to start from
gets its usual zoom with the first loc. It asks for the location permission when that is missing, and a toast says why there is no new loc.

Corrections are about the vehicle that was shown: it stands there now, as a park pin set by hand. They have *Undo* in a snackbar, as have *Swap vehicle* and *Delete vehicle*. The places are only detected while the location is changed. The camera
moves when the answer, the mode or the height of the sheet changes, and keeps clear of the sheet. The details that were open are open again when Android ended the app behind the camera app.

When a vehicle has just become a tracked one, added or claimed, it is the one shown and, while guesses are shown, a dialog offers *Hide guesses* (`pins.showGuesses`
off) or *Show guesses*, with *Don't ask again* (`pins.askAboutGuesses` off). It waits until the snackbar with *Undo* is gone and the details are closed.

**Pins show what is known, without words:** a tracked vehicle is a solid pin, a guess and a numbered detected place are see-through with a dashed outline
(`PinLook.isGuess`), and what has left is faded. Badges in lists (`PinBadge`) look the same. No sentence says how sure the app is or who set a pin.
Around each is a shaded circle of its accuracy, as around the locs of the raw data: that of the end of the trip, or what the user said. Where it isn't known the circle is `pins.handAccuracyMeters`.

**Notification after parking** ([spec](../specs/parking-notification.md)): *Red car parked*, with how far away that was and when. A tap opens the
details of that parking here, *Change location* its location chooser. There is one at most; it goes when the vehicle leaves.

## The basemap without a network
Every map waits at most `map.streetsPatienceSeconds` for the streets (they come at once when MapLibre still has them in its cache). When they fail or
take longer, the pins, circles, lines and the phone's own dot are drawn on an empty basemap in the colour of the streets' background, and everything on
the map works as usual. A crossed-out cloud (`NoStreetsIcon`) above the my-location button says so until the streets are there. On Home a pin alone
tells nothing then, so the map of the answer shows it together with the phone: once for each answer, or when the phone's place is known later, but not
after the user moved the map (`ShownCameras`). A trip, the details and a location chooser keep their own camera. Without a network, or after another map waited in
vain, it waits only `map.streetsBriefPatienceSeconds`, for what is in the cache. The streets come by themselves: they are asked for as soon as the phone gets another network and when one returns to the app, and
else every `map.streetsRetrySeconds` while the map is on the screen. The camera and what is drawn stay when they arrive. How: [architecture](architecture.md#the-basemap).

## Location chooser (`LocationChooser`)
The one way to point out where a vehicle is: in *Add vehicle*, in *Change location* on Home and on the page of a parking. The map moves under a fixed pin with the look of that vehicle, while its own pin fades at the old place; the pin stands
in its middle, with the address bar over it and [*My location*](#home-homescreen--homeviewmodel) at the bottom right.

The **detected places** are numbered on the map (not on the page of a parking, which moves only the pin of that parking): where drives and rides of the last `pins.candidateHours` ended, older pins and marks in that time, where a trip
took a tracked vehicle in that time however long it had stood there (it may have been a bus), and guesses of the last `pins.guessDays`, shown on Home or not
(but for the one it is about). Where another tracked vehicle stands is not among them, but a ride that ended beside it is: two can stand side by side.
The row *Detected places* below the map has their number (or *Searching…*, *None*) and unfolds their list,
newest first, while the map stays in use. Unfolding it zooms the map out until all of them are in view, with the same point under the pin. A tap on a row or a marker puts that place under the pin and picks it; whatever moves the map lets go of it.

The address bar (`PlaceSearchField`) brings the map to an address or a named place: close up for something in a street, `pins.addMapMeters` wide for a
town or area. What was asked for last wins: dragging the map, picking a place or *My location* ends the search. A toast says when nothing is
found or there is no connection. It is empty each time one begins to choose.

**Accuracy ring** (`AccuracyRing`): a ring around the tip of the pin shows how accurate the
place becomes, with the metres below it. It always starts at `pins.handAccuracyMeters` (10 m). Dragging it anywhere on its edge makes it
wider or narrower; letting go zooms the map to `pins.ringViewRatio` (4) times its radius, so that it can be dragged both ways again. The map never moves with it, a pinch
that begins on it zooms as anywhere else, and a tap on it is for the pin below it. It is on scale, so on a map that is far out it is too small to see until one zooms in. A picked detected place has no ring: it keeps its own accuracy.

The map follows where it begins (the phone, or the parking) only while the user hasn't moved it or asked for something.

## Add vehicle (`AddVehicleScreen` + `AddVehicleViewModel`)
The [location chooser](#location-chooser-locationchooser) on a map `pins.addMapMeters` wide around the phone. Below it are a name and next to it a number plate if wanted, all logos,
*Add here* and the detected places. Which trips take the vehicle along isn't asked: the logo tells (`PinIcon.transport`), or for a star, heart, parking
sign, moped or scooter the detected place that was picked last, also after moving the map from there, and else it is a drive. Changing the logo later is only about the look. A picked guess becomes the vehicle, so its earlier parkings come along. It asks for the location permission once; without
it one moves the map.

## Parking details (`ParkingScreen` + `ParkingViewModel`)
The same content in two places (`ParkingAbout`): in Home's sheet for what is shown there, and on a page of its own, with a small map, for where a trip in the
history ended. The page has above it what is parked there: its pin, its name (or else what its logo shows, or *Car*, *Bicycle* without one), its number plate if entered and the time, with *Navigate*, also to where something stood before, next to it the icon to [share](#share-sharebutton) where it is, and beside the name the [menu](#vehicle-menu-vehiclemenubutton).
Its map also has the other pins that Home has, each where it is or was last, but doesn't zoom out to them; tapping one does nothing. Where the
vehicle of the parking itself stands now isn't on it.

The **last trip** is only on the map, not in words. While the vehicle is under way it is the **current trip**, from the parking it left
to the newest loc; it grows with each loc, and the map keeps it whole in view, also in Home's answer, until the user moves the map or taps *My location*. The map opens on its whole way; on the page *Show location* zooms to where it is parked and *Show trip* back.
Without locs of it in the log the map shows no trip and the page doesn't have that button. Home looks it up while the sheet is still low, so that it is there on opening, and keeps the last
outcome while it reads the log again. *Swap vehicle* (only for a
pin that is there) opens a dialog with what it can be instead (`SwapDialog`): the other parked ones of that transport, the one under way, the other vehicles and *New vehicle*. The
choice can be undone.
A parking can't be removed: when it is wrong, one says where the vehicle is or which one it was.

*Change location* (on the page only for what is there) opens the [location chooser](#location-chooser-locationchooser) until *Set here*; on Home that is the mode above, on the page it
moves the pin of this parking, without detected places, and a tap on that pin does what *Cancel* does. *Undo* puts a moved pin back. Below it, under *Parking situation*, a
**photo** and a **note**. The photo is taken or chosen with the same icon buttons as the picture below, for a pin or a parking mark; tapping the photo shows it over the whole screen. They belong to this parking
and stay with it in the history.

### Share (`ShareButton`)
The icon next to *Navigate* sends where the vehicle is through Android's share sheet, as text: its name, with the question mark of a guess, a Google Maps
link and the note. Not in Home's low sheet, which is only for finding it, nor for what isn't parked there now, such as an older parking from the history: somebody would be sent to where it no longer is.

### Vehicle menu (`VehicleMenuButton`)
Right of the icon and the name is a ⋮ with what one can do to the vehicle: *History* (its [trips](#history-historyscreen--historyviewmodel), only on Home), *Swap vehicle*, *Change location* and *Delete vehicle*, each only when it
can be done. On Home it is there in the low sheet too. What it opens is a popup over the screen, as is the editor: the sheet or page stays as it is, so
the parking that one is looking at doesn't move away.

### Edit vehicle (`VehicleEditor` + `VehicleViewModel`)
Tapping the icon of a park pin, which has a small pencil on it (not in the low sheet, which is for finding it), opens a dialog with the icon as it is
now, the name, the number plate, the picture, the logo and the colour of its vehicle. *Done*, back or a tap beside it closes it. Every choice is stored at once, there
is no *Save*. Three icon buttons are for the picture: one opens the system's photo picker and one the camera app, so neither needs a
permission. A picture goes before the logo; the third removes it, which brings the logo back. An unreadable one says so and changes nothing.

### Delete vehicle
Only for a tracked vehicle, as a guess is none, and only on Home: the page of one parking is about that parking. It asks "Delete Red car?" first and says that
where it was parked stays in the history. Then the vehicle is gone from Home, and the snackbar names it and still offers *Undo*. It leaves from where it stands, and its
parkings keep its name, which can't be edited any more.

## History (`HistoryScreen` + `HistoryViewModel`)
The [trips](../specs/trip-history.md) of the vehicle it was opened from, or of a guess all of them: a map, and below it a card (`HistoryCard`) that lists them, the newest first,
with when, with what and how far. The chip on the card chooses a vehicle, *All trips* or *Unassigned*; the filter icon adds *Walking* and *Standing still*, which have a dot in
their class colour. On the map are the `pins.historyTrips` from the first row in view on, each a line in the colour of its vehicle with the pin where it ended; the camera
follows when the list is at rest. A tap on a row, line or pin selects a trip: the map zooms to it, the others fade, and its row unfolds with
the vehicles it can be given to, *Unassigned* and *Parking* (the page above). A second tap or back puts the map back where the user had it. Giving it away has the *Undo* of a swap.
A round progress sign is the last row while the log is searched further back; *No trips* when there are none.

## Tracking (`TrackingScreen` + `TrackingViewModel`)
In Settings. `TrackingBanner` is the short form on the home screen: only there when tracking is off or something needs action; not that it is off when Home itself offers to start it.
Kept compact, with no explanatory text and no restated setting values: whether
tracking is on, a Start/Stop button, the number of stored locs, the latest loc
(time and accuracy; coordinates are on the GPS check screen), the latest
**activity estimate** (most likely type and confidence, e.g. "Walking (80%)";
no line when there is none, or when it only says *Tilting* or *Unknown*) and **Recording settings**. Messages appear only when something needs action: precise location
denied or only approximate, location switched off in the system (re-checked
each time the screen resumes), tracking stopped by itself or couldn't start ([why](location.md), until *Start* is tapped), the activity
recognition permission missing, or, once precise location is allowed, a hint
that the phone [restricts the app in the background](location.md#restricted) or that background location or notifications aren't allowed, with one **Open app settings** button for all. Start asks for fine + coarse location and, on
Android 13+, notifications, and on Android 10+ activity recognition (optional:
tracking starts without it). The tracking notification has a title and a Stop
action; tapping it brings the app forward, as its launcher icon does. Swiped
away while tracking, it comes back. If tracking couldn't resume after Android
ended the app or after a [restart](location.md#restart), another notification says so and starts it when tapped. One also says so when it stops by itself later on, and
also when tracking is on but [records nothing](location.md#blind); the screen and the banner then say it too,
the banner without what to do when no locs come in.

## Raw data
Two views of all that was recorded, with a switch between them that keeps the state of the other: the **Map** and the **Timeline**, for my own log or an
opened export. The only way there is Settings › Advanced in developer mode (`app.developerMode`, off by default), none from Home or a parking;
opening an export shows them by itself.

### Map (`MapScreen` + `MapViewModel`)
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
or when you come back after both have been left. When the camera has fitted, changing the time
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
The locs of a move stay single dots, each in the class of its activity period. Stops in one place are bridged across gaps of up to 30 minutes when no loc and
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
time, accuracy, the activity class and the activity estimate that belongs to the loc (if any); it
sits at the top, so it never covers the attribution at the bottom. The compass
margin follows the status bar inset that the top bar leaves over. With no locs the map shows the default
view (the Netherlands) and a card "No locs recorded yet."

**Camera** (`MapCamera`). Every move is instant. A time range of a log not fitted yet is fitted first; on top of that, one of
these moves the camera, the first that applies:
1. a request: *Show on map* from the Timeline (a place at street zoom; a selection's track, else the playhead), *Zoom to
   selection* (the same), previous/next (the playhead, zoom kept) and [*My location*](#home-homescreen--homeviewmodel) (the phone, also with an
   opened export). It waits until the Map shows the chosen time range; one
   with something to show stops playback and *Follow*, one without is dropped;
2. playback: centred on the cursor dot;
3. follow live, while tracking and not turned off: centred on the newest loc, zoom kept (also right after a fit).

A finger on the map, a tap that selects and a long-press drag turn *Follow* off. Returning to the map or rotating keeps the
camera, the tap card, the tapped parking mark or park pin and the Filters sheet (not after the app was killed).

### Overlays ([spec](../specs/park-pins.md#map-overlays))
Two chips under the *Filters* button switch the two overlays, each by itself; both are settings, so they are remembered.
- **Park pins** (`map.showParkPins`): a drop in the colour and with the logo chosen for its transport in Settings ›
  Detection settings (default: a blue car, a green bicycle), its tip on the place. Pins are over the track, of any age, whatever the time range,
  and wait for no analysis (`MapViewModel.overlays`). A tap on it (8 dp around, not under the
  tip, where the stop is) opens a card with the time and *Delete pin*; the snackbar has *Undo*.
  An opened export has no pins, so the chip is gone then. `ParkPinLayer` draws one image per look and each pin names its image. The logos are
  Material icons (`ic_pin_*`, Apache 2.0, copied in as vector drawables).
- **Raw data** (`map.showRawData`): everything below, chosen further by the layers in *Filters*. Off hides all of it, with the legend, the
  control bar and the action sheet, and a long press selects nothing. The selection is kept (a tap doesn't clear it), for the Timeline and for when it is
  switched on again. *Show on map* from the Timeline still moves the camera, but doesn't switch the overlay on. An export opens with it on, whatever its settings say.

**Activity classes and colours.**
Every tracked moment has one of four activity classes (`core.model.ActivityClass`), which the
[classification](../specs/activity-classification.md) takes from speed, distance and Google's estimates together, in steady *activity
periods*. Each dot and stop is filled with the colour of its class, and each line piece has that colour too (`ActivityColors`; light and
dark values pinned by `ActivityColorsTest`): Vehicle blue, On foot orange, Bicycle aqua, Still grey. A dot has a 1 dp outline
(`#1f1f1f` at 70 % alpha in the light palette the map uses; white in the dark one) and, outside it, a 2 dp
surface ring; the ring is a second circle layer below the dots. The colours
reach the layer as per-feature properties (`fill`, `ring`, `ringWidth`, `surface`,
`haloRadius`), so one layer styles all dots. The map always uses the
light-mode colours, outline and surface ring, because the OpenFreeMap liberty
basemap is light in both app themes (the dark palette stays in `ActivityColors`
for the Timeline). Blue, orange and aqua are a set validated for colour-vision deficiency, Still is a neutral. The hues
don't reach 3:1 contrast everywhere (against the light basemap: orange 2.63, aqua 2.32, blue 3.77), hence the second cues: the outline,
the legend and the class name on the card. Colour is never the only cue: the tap card has a "Class: …" line, the same class as the dot,
and the map carries a legend. Google's types *Tilting* and *Unknown* belong to no class and no text names them.

**Legend overlay** (`MapLegend`). A compact card in the map's bottom-left corner, 64 dp above the map's bottom edge so it clears the
logo and attribution button, and at the opposite side and end of the screen from the Filters column, the tap card and the compass.
Collapsed it is a small "Legend" chip; expanded it has one row per activity class and no other: a sample and the name. The sample
(`ActivitySample`) is one dot on a piece of its line, both in the class colour, with the map's casing, outline and surface ring; the
Timeline's legend uses the same. Tapping the card toggles it (it consumes the tap, so the map
doesn't see it). The state is the setting `map.showLegend` (default on, so it survives a restart and can be changed in
Settings › Advanced › Raw map display); `MapViewModel.setShowLegend` writes it. Always the light palette on a translucent white card, like the dots. The Filters sheet
has no legend.

**The coloured track** (`buildMapFeatures` and `MapLibreAdapter`). The line is one `LinePiece` between each two successive visible points
(hidden inaccurate locs are not endpoints, so there are points − 1 pieces), in the class of its activity period. A piece across more than
`detection.maxGapMinutes` is *untracked*: it is not drawn at all, and neither the selection highlight nor the playback cursor crosses it
(the cursor waits where the track stopped). The source has one feature per drawn piece with a `color` property, in two layers: a 5 dp
casing (`#1f1f1f` at 70 %) under a 3 dp line, with round caps and joins.

### Dashboard controls
The screen is the map with the **control bar** under it. While something is selected the **action sheet**
lies over the bottom of the map (the legend hides), so the map never changes size. The sheet covers at most
half the map and scrolls inside. It lies directly on the control bar; the logo and attribution move up to
just above it. While it is open the camera centres in the part above it, and a tapped place under the sheet or the tap card moves clear of both.
The geometry and state rules are pure functions in `feature.map`; `MapViewModel` holds the state, and
the selection and playhead live in `core.selection.SelectionStore`, shared with the Timeline.

- **Control bar:** play or pause, the speed (1×, 60×, 600×; tap to cycle), *Follow* (only while
  tracking after you panned away), previous and next *Stop*,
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
- **Action sheet** (`core.actions.ui.SelectionActionSheet`): *Add parking mark* (the selected loc's or stop's place); *Zoom to
  selection*; *Show in Timeline* (the Timeline shows the selection); *Close*. For the activity period that holds the selection, or the
  tapped piece of a line, there is *Merge Bicycle 22:15 – 22:24 into Vehicle* for the class of each period it touches, and *Undo merges in …* when it holds one
  (`PeriodEditButtons`). Between two periods of one class a merge joins all three. Of a period that still goes on, it merges what there is so far. An edit (a parking mark added or deleted, a park pin
  deleted, a period merged) shows a snackbar with *Undo*. While an export is open the sheet says editing is off.
- **Layers:** Detection (dots, line, accuracy circles), Parking marks ("P" pin with its accuracy circle; tap it for its time and *Delete mark*) and Segment
  boundaries (a tick across the line where a stop and a move meet, moved 17 px off the stop's dot; hidden with the Detection layer). A
  selection inside one stop is a disc wider than the stop's dot, so it shows around it.
- **Tuning:** the *Advanced* sliders take their ranges from `defaults.json`
  (`detection.significancePercent` on a log scale). The map recomputes on release, and a newer value
  cancels a recompute still running. *Reset detection* restores the defaults.
- **Inspect:** the tap card of a single loc opens every stored column (the speed with its accuracy when known), the matched activity estimate
  with its age (no line when it only says *Tilting* or *Unknown*), the loc's class and activity period (class, start–end), what each kind of evidence says about the loc by itself (the share
  per class of its own speed, of the way to and from it, and of Google's estimate, unweighted; a kind without evidence is left out) and the
  distance and time to the previous and next loc.

### Timeline (`feature.timeline`)
It is the day view of an agenda: time runs top to bottom, earliest at the top. Above the agenda:
- the time-range chips of the map's Filters sheet (`TimeRangeChips`, the shared `map.timeRange` setting, so
  the two always show the same range; the chip changes together with its data; one scrolling row), the four-class legend and a note when activity
  recognition isn't allowed;
- the **day header** of the day at the top edge, always the same height (one line each and the bar, so
  scrolling across days doesn't resize the agenda): date, number of stops, distance and a thin stacked bar of the
  time per activity class (from the activity periods) with the hours under it. Distance is the straight lines from each stop or loc to the next, leaving a stop from
  its position: a lone loc inside a stop or at its end adds nothing, nor does a step over more than `detection.maxGapMinutes`; a step
  counts on the day it starts. It counts the data of the time range, so a day the range cuts is counted in part;
- one scrolling row of chips: *Now*, previous and next day, *Date…* (only days with data) and 1 h / 6 h / 24 h.

On a short screen (landscape) everything above the agenda scrolls, so the agenda keeps 240 dp, or
70 % of the screen when it is shorter than that allows.

**Agenda** (one `Canvas`):
- the **hours**: a *time gutter* (48 dp, wider when the times need it) with the time of every hour (fewer when the lines of text would touch, more when zoomed in)
  and a line across the screen at each. Each local midnight has a line with the date, so DST days are 23 or 25 hours;
- the **events**: every activity period is a rounded block in its class colour, with the class and its start and end times in it: on two
  lines, on one, or none when the block is too low. While the top of a long event is scrolled away its text stays at the top of the
  screen. Untracked time is empty. From the same analysed track as the map, so with its merge and hide-inaccurate settings. The text is black, which reads
  better than white on all four colours;
- the **now line**: red, with a dot at the gutter; the rest of today is empty below it.

**Gestures:**
- dragging scrolls; pinch zooms from 10 minutes to 24 hours per screen height around the fingers, and a
  double tap zooms in ×2 around the tap. Whole days can be shown: from midnight of the day the data starts on to the end of today;
- the view starts at 6 hours with now three quarters down, or at today's midnight when that is later, so the 24 h chip shows
  today. It follows the clock, once a minute and on new data, never while a finger is on the agenda, until it is
  scrolled, pinched or sent to a day; *Now* makes it follow again. Previous and next day and *Date…* show the day from midnight on. Zoom and scroll live in
  `TimelineViewModel`;
- a drag in the gutter scrubs the **cursor** (the shared playhead): a line across the events and a card with
  the time, Google's estimate (no line without one), the activity class and the speed;
- long-press and drag selects a time range; the ends snap within 12 dp to locs and the edges of stops, and can be
  dragged afterwards;
- a tap clears the selection, sets the cursor and shows the card: the event (its class, start and end) and the loc or stop within 24 dp, every
  confidence of the estimate there, *Show on map* (selects it and centres the map there) and *Select* (opens the sheet for it, so a parking mark can be added), and the merges of the event, as in the action sheet. A tap that
  hits no event, no estimate that says something and no loc or stop shows "No data", with *Show on map* disabled.

A selection opens the Map's action sheet (`core.actions.ui.SelectionActionSheet`, at most 45 % of the agenda,
over it) with *Zoom to selection* and *Show on map* in place of *Show in Timeline*, and each edit shows the
same *Undo* snackbar. The selection and playhead are `core.selection.SelectionStore`, so both show the
same ones: *Show in Timeline* brings the selection on screen (zooming out if it doesn't fit), *Show on map*
moves the camera to it.

- **Drawing:** only what is in the visible span, found by binary search; no chart library. Its
  `contentDescription` is "Timeline 14:00–16:00, mostly Vehicle", or "… no activity data".
- **Empty:** "No activity estimates in this time range" when there are no estimates or locs.
- **Data:** the `DataSource`: the user's own log, or an opened export with the import
  banner on top (the sheet then says editing is off), exactly as on the map.

## Settings (`feature.account`)
The **menu** (`SettingsMenuScreen`) lists the pages; its overflow has *Reset all*, *Save to file…* and *Load from file…*, which are about
all settings.

- **Pages of settings** (`SettingsScreen` + `SettingsViewModel`, one per `SettingsPage`): each setting is on exactly one, by its
  group. A row shows the title, a one-line summary, the value
  with its unit and a dot when it differs from the default; numbers and dates
  open a dialog with the range and *Reset to default*, booleans are switches,
  enums a single-choice dialog. **Advanced** has the switch of developer mode and what that opens. See [settings](settings.md).
- **Data & storage** (`DataScreen` + `DataViewModel`; [spec](../specs/data-export.md)): three entries, *Backup settings* and the
  messages under them.
  - **Export…** opens a dialog: the range as chips with the same choices as the map's time filter (Today, Last 24 hours, Last 7
    days, All, Custom… with the same date-range picker), the map's current choice preselected; the number of locs and activity
    estimates the file will hold; the warning that the file contains the location history and the settings; then **Share** (writes
    the file to the cache and opens the Android share sheet through a `FileProvider`) or **Save…** (a `CreateDocument` picker
    named `dudepark-export-<first day>_<last day>.json` (local days; an open start is my oldest loc, an open end today)) or Cancel. The work runs off the main thread and streams. A snackbar says
    when saving worked or failed.
  - **Open export…** (`OpenDocument`) opens a file someone else exported (see *Viewing an export* below); a refused file shows
    why in red under the entries (not an export, newer format, damaged, could not be read) and changes nothing.
  - **Restore from backup** (moved here from About): opens the system file picker (starting in `Documents/DudePark/`), where several files can be picked, as there are small and full copies; afterwards
    a message says e.g. "Restored 120 locs and 40 activity estimates (15 already present)", or why the file was refused (newer
    database version, not a Dude Park backup). After only small copies it says that the location history is in the full ones. If the backup carries settings, a fresh install (no override outside `map.*`) gets
    them applied; otherwise a dialog asks *Replace* / *Keep mine* ("saved <date>"), unless they are the same or mine only came from another backup: then those saved last count. A backup without usable settings says so.
  - While an export is open, a first row says "Viewing <file>" with **Close export**.
- **About** (`AboutScreen` + `AboutViewModel`): a plain overview of
  `label   value` rows in four groups, with no explanatory text. **App**:
  version name and code, commit, database version, settings version, install
  ID (first 8 characters). **Environment**: device model, Android version
  (API level), Google Play services version, activity recognition
  (`available`, `no-play-services` or `not-granted`), MapLibre version, map
  tiles host. **Permissions**: location (precise / approximate / denied),
  background location, notifications, physical activity, and background use (allowed / [restricted](location.md#restricted)). **Data**: locs,
  activity estimates, oldest loc date, database size, last backup (or
  "never"), imported file (the name of the export being viewed, or "none") and Parking marks (count). A value that can't be read shows "—". The pure `AboutRows`
  builder turns `AboutData` into the rows; values are selectable and *Copy
  all* in the top bar copies every row as plain text. Values that aren't
  observed (permissions, Play services, database size, last backup) are
  re-read when the screen resumes; the imported file follows the open export.
  About has no other buttons: *Restore from backup* is in Data & storage.
  Below these are **App closed**, Android's own list of when and why the app's process ended, with its description ("—" before
  Android 11, which keeps none), and **Errors**, the last 5 uncaught errors (time and class; a press unfolds the version, thread and
  stack trace). *Copy all* takes both along, with "[message left out]" for the messages of the errors and Android's descriptions,
  which can name a location or a file; they can be selected by hand. Before Android 13, which shows it itself, a toast says
  "Copied". How they are kept: [data](data.md#errors-of-the-app).

### Viewing an export
While an opened export is the data source (`DataSource`, [data](data.md)), the raw data shows the export's locs and estimates
instead of your own, under a **banner** at the top: "Viewing <file name> · <model> · <range> · Close" (the range in the sender's
zone, from–to to the minute, `…` for an open end, "all" without bounds). The banner's ⋮ menu has a **Use my settings** switch:
off (the default) runs the detection with the sender's settings from the file, so their result is reproduced; on, with a snapshot
of yours (a file whose settings can't be read starts on yours, with the switch disabled). The map's time range is *all* while
viewing, because the export already is the sender's range. The home screen and recording are not affected: tracking keeps writing to
your own database. Changes in the Filters sheet change the in-memory copy only: nothing is written to `settings.json`. Opening a
file (from Data & storage, or from another app) opens the raw data's map, also without developer mode. **Close export** deletes the import and goes back to your data;
an open export does not survive a cold start. The Timeline has the same banner. The compass keeps the status-bar offset it has without the banner.

## GPS check (in Settings › Advanced, developer mode)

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
