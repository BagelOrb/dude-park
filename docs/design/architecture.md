# Architecture

How the parts fit and the rules that keep them apart. To find the file for a change, use the [code map](code-map.md);
platform and library choices are in [technology](technology.md).

## Principles
- **Android's app architecture:** Compose screens, ViewModels that expose immutable state as `StateFlow`, repositories
  as the source of truth, and detection as pure Kotlin.
- **Deep modules at clean seams** ([coding standards](../development/coding-standards.md)): a small interface with much
  behaviour behind it, and an interface only where something varies (a real adapter and a test fake count).
- **Platform at the edges:** Android, Play Services, Room and MapLibre stay in adapters. What decides something (recording,
  detection, the camera, the Timeline's geometry) is plain Kotlin, tested on the JVM.
- **Manual dependency injection:** `AppContainer` builds the long-lived objects. No DI framework.

## Packages
One Gradle module (`:app`), sources under `app/src/main/java/com/bagelorb/dudepark/`:

| Package | Holds |
|---------|-------|
| `app` | Application, `AppContainer`, `ViewModels.kt`, the activity, the activity-estimate receiver, the routes and three navigation graphs |
| `domain.detection` | the track from locs and estimates: segmentation, bridging, the pieces between points, the class of an estimate |
| `domain.classification` | the activity class of each point and piece of a track, and the activity periods |
| `domain.pins` | trips read from the track, which park pins they add and remove, and which pins are of the same vehicle |
| `domain.parkings` | the parkings that pins, marks and rides add up to, and the trip that ended at one |
| `core.model` | the data types everything speaks: `Loc` (with its optional `LocExtra`), `ActivityEstimate`, `ActivityClass`, `ClassCorrection`, `ParkingMark`, `ParkPin`, `Vehicle`, `TimeFilter` |
| `core.data`, `core.database` | repositories (`OwnData`: my own ones together with the settings); Room entities and DAOs behind them |
| `core.datasource` | own data or an opened export |
| `core.track` | the analysed track the Map and the Timeline share |
| `core.selection` | selection, playhead and camera request the raw data's map and Timeline share |
| `core.actions` | adding and deleting parking marks, deleting park pins and merging activity periods, with undo; the action sheet (`core.actions.ui`) |
| `core.pins` | keeping the park pins up with the own log |
| `core.parkings` | finding the parkings in my own data, announcing new ones, and correcting them |
| `core.vehicles` | what the user changes about the vehicle of a pin |
| `core.pictures` | reading a picture the user gave and making it small |
| `core.settings` | the [settings](settings.md) |
| `core.export`, `core.backup` | the export file and `imported.db`; the backup copy and restore |
| `core.location`, `core.activity` | positions, places by name and activity estimates from the platform |
| `core.exits` | why the app stopped before: its uncaught errors, and Android's list of its exits |
| `core.environment`, `core.ui` | facts about the device; theme and shared composables |
| `feature.tracking` | the tracking screen and its banner, the GPS check, the recording service |
| `feature.map` | the raw data's Map; `feature.map.parkings`: home, history, the details of a parking and its vehicle; `feature.map.maplibre` is the map view of both |
| `feature.timeline` | the Timeline |
| `feature.account` | the settings menu and its pages, Data & storage, About, the banners of an opened export and of damaged data |

Tests mirror these packages; shared fakes and builders are in `core/testing`.

## Dependency rules
`scripts/check-architecture.py` enforces them, without exemptions:

1. `core.model` ← `domain` ← `core` ← `feature` ← `app`: a package imports its own layer or one further left.
2. A feature imports no other feature and not `core.database` (it reads through `core.data`).
3. `core.model` and `domain` are pure Kotlin: no Android, `R` or `BuildConfig`.
4. In `core`, Compose only in packages with `ui` in their name.
5. No cycles between areas (`core.actions` and `core.actions.ui` are one area).
6. Only `feature.map.maplibre` imports `org.maplibre`.

So features meet only in `app`, which wires their callbacks to navigation, and Android creates `TrackingService`, which
gets its objects from the application through `TrackingHost`.

## Data flow
Recording (`TrackingService` hosts the recorder):

```text
LocationSource ──▶ StillSkippingSource ──▶ LocationRecorder ──▶ LocRepository ──▶ Room
newest estimate ──▶ ┘                          ├──▶ switches ActivityUpdates ──▶ ActivityEstimateReceiver ──▶ ActivityEstimateRepository ──▶ Room
                                               ├──▶ ParkPinKeeper ──▶ ParkPinRepository ──▶ Room
                                               │         └──▶ ParkingAnnouncer ──▶ ParkingNotification
                                               └──▶ BackupRefresher ──▶ full backup copy

any other table of Room than the log ──▶ ChangeBackup ──▶ BackupRefresher ──▶ small backup copy
```

Beside it `BlindWatch` watches for a [recording that records nothing](location.md#blind).

The parkings, on the home screen and in the details, and the trips in the history:

```text
own park pins, parking marks ──▶ ParkingFinder.current ──▶ HomeViewModel ──▶ HomeScreen
own log ──▶ readTrackLog ──────▶ ParkingFinder.others, .trip
                     └──────▶ TripHistory (a day at a time) ──▶ HistoryViewModel ──▶ HistoryScreen

history ──▶ VehicleActions.assign
screen ──▶ ParkingActions ──▶ VehicleActions ──▶ park pins, vehicles (own data only)
                 └──▶ ParkingDetails, when a parking is only moved
details of a parking ──▶ ParkingDetails ──▶ place and note on own parking marks, park pins; parking photos
vehicle screen ──▶ VehicleActions ──▶ vehicles ──▶ own park pins (each carries its vehicle)
```

`domain.parkings` decides what counts as a parking and which one is current; `ParkingFinder` only feeds it. The answer needs no analysis, so it
is there at once; the log is analysed only when the other parkings or a trip are asked for (again with each loc while the shown vehicle is under way), with the same `readTrackLog` as the
`ParkPinKeeper`, so they can't disagree. A `ParkingSource` says what a parking comes from; it is in the route, so the details survive the end of the process.

Showing and editing the raw data, on the Map and the Timeline:

```text
own repositories ─┐
                  ├─▶ DataSource ──▶ TrackAnalysis ──▶ MapViewModel ──▶ MapScreen
imported.db ──────┘  (rows, settings)             └──▶ TimelineViewModel ──▶ TimelineScreen
own park pins ──▶ ViewedParkPins ──▶ TrackAnalysis.parkPins ──▶ MapViewModel.overlays

screen ──▶ MarkerEditing ──▶ MarkerActions ──▶ parking marks, park pins, class corrections ──▶ own data only
```

The parkings, the tracking screen and About read the own repositories directly, also while an export is open.

## The shared track
`AppContainer` holds one `TrackAnalysis` over the `DataSource`, so the Map and the Timeline always show the same track.
- A change of the log, the time range, the export or a setting detection depends on (`detection.*`, and the switches
  *Merge stationary periods* and *Hide inaccurate locs*) runs `analyseTrack` again, off the main thread.
- Another time range, export or setting cancels a run still going. New rows of the same log don't: they wait for its end and one run
  takes them all. So a run longer than the time between two locs still finishes while tracking, and the track follows it by at most two runs.
- `FittedBlocks` keeps the segments of each block from one run to the next, so a new loc only fits its own block again. That block
  is always fitted whole: a loc more changes the median interval, on which the correlation of all its locs depends. A gapless week
  is one block of about 10 000 locs and takes about 10 s on a 4-core computer; with a gap every night, a new loc
  takes from 0.01 s in the morning to 0.2 s at the end of the day.
- A class correction only classifies the detected track again, after a run still going. A parking mark or any other setting runs nothing.
- A `TrackView` is consistent: its settings, its log and its track belong together. `ViewedData.current` holds whose log is
  viewed and its settings in one value, and a mismatched pair is held back. So a ViewModel doesn't combine
  `settings.settings` into screen data itself; only the Timeline's range chip uses it, before the first track.
- It runs only while one of them collects it. The start of *Today* and *Last 24 hours* is taken again only when the
  range, the viewed log or `detection.estimateMaxAgeMinutes` changes, or after both have been left.
- The park pins only pass through: they wait for no run, so a long one doesn't hold them back.
- `withTrackData` builds a screen's own data (map features, Timeline events) once per track, not on parking mark or layer changes.

## Wiring and state
- `ViewModels.kt` names what each ViewModel gets. A constructor defaults only what production really
  uses, so a forgotten dependency doesn't compile.
- Each ViewModel lives with its back stack entry; switching between the Map and the Timeline keeps the state of the other.
- What the Map and the Timeline share goes through `SelectionStore`: the selection, the playhead, the `MapRequest` that asks the Map to move and the
  Timeline request behind *Show in Timeline*.
- The Map's and the Timeline's ViewModels each have their own `MarkerEditing`, so only the screen that edited shows the outcome. While an export is
  open the writes of parking marks and class corrections refuse.
- Lasting choices are [settings](settings.md) (the Map's filters too); `ViewedData.settings` is a copy in memory while an
  export is open.

## The map and its camera
`MapScreen` uses no MapLibre types: it gets the `MapHost` and camera driver handles and plain values. Everything drawn is
plain data first (`MapFeatures`, `Overlays`), which `MapLibreAdapter` turns into layers. Only `MapCameraDriver` moves the camera. The moves for a
window, a request, playback and follow live are decided by the pure `MapCamera` from one snapshot (`CameraInput`);
`MapViewModel` owns it, so it survives rotation and a visit to the Timeline. The shift of a tapped place clear of the cards is
separate: `TapShiftEffect`, with the pure `tapShift`. The rules: [ui](ui.md).

### The basemap
What lies under the drawn layers is a MapLibre style, and a style change drops all sources, layers and images. Three facts of MapLibre 13.8
shape `bringStreets`, which decides when a map gets which style (`MapLibreBasemap` carries it out):
- A style that fails to load leaves the map without one, so nothing can be drawn, and without a network MapLibre puts the request off without
  telling. So there is a time limit too, and then the empty style, a text in the app, takes its place; it loads within the call and ends MapLibre's own attempts.
- `setStyle` takes the images of the old style away at once, before the new one is there. A second attempt by address would therefore
  hide the pins for as long as the server takes to answer. So `BasemapServer` downloads the style beside the map, and only its text goes to `setStyle`.
- The native camera only takes the place a style asks for while it was never moved, so the camera stays.

`MapHost.style` becomes another object then, and the effects that draw have it as a key, so each draws its data again.

### The size of the map
MapLibre 13.8 (Vulkan) takes on a new size of its view only after some more drawn frames, and a map on which nothing moves draws none. So
Home shows its map only once the sheet is measured, so it doesn't start at the height of the screen, and `MapHost` has a map draw on for a
few frames after each later resize, such as when the sheet's answer changes (`ResizeFrames`).

## When to split into Gradle modules
When the build gets noticeably slow, a package rule is broken in review more than once, or a second app needs `core` or
`domain`. The packages are shaped for it: a package becomes a module.
