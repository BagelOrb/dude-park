# Architecture

How the code is organised, where it's heading, and the rules that keep it
that way. Looking for a file? Use the [code map](code-map.md). Platform and library choices are in [technology](technology.md).

## Principles

- **Official Android app architecture**: a UI layer (Compose screens +
  ViewModels exposing immutable `UiState` via `StateFlow`, unidirectional data
  flow), a data layer (repositories are the single source of truth), and a
  pure-Kotlin domain layer for the detection logic once it exists.
- **Deep modules at clean seams** (see [coding standards](../development/coding-standards.md)):
  small interfaces with a lot of behaviour behind them. A seam (an interface
  with swappable implementations) is only introduced where something actually
  varies: a real adapter plus a test fake counts.
- **Dependencies point inwards**: `core.model` ← `domain` ← `core` ← `feature` ← `app`;
  a package imports only its own layer or one further left.
- **Platform at the edges**: Android framework, Play Services and Room live in
  adapters (`core.location`, `core.database`, the tracking service). Logic that
  decides things (recording, later detection and pruning) is plain Kotlin and
  runs in JVM unit tests.
- **Manual dependency injection** through one `AppContainer` created by the
  `Application`. No DI framework until the graph is big enough to hurt.

## Target structure

Where the app is heading. Each box will become its own Gradle module once
the app is big enough to benefit (build speed, enforced boundaries).

```text
:app                    Application, AppContainer (DI wiring), MainActivity, navigation
:core:model             Pure Kotlin domain types: Loc, ModeChange, Vehicle, …
:core:database          Room database, entities, DAOs, migrations
:core:datastore         User preferences (DataStore)
:core:location          Location + Activity Recognition adapters behind interfaces
:core:data              Repositories: the single source of truth the features use
:core:ui                Theme and shared Compose components (incl. map composables)
:core:testing           Test fakes and fixtures shared by all tests
:domain:detection       Pure Kotlin: mode-change filters, candidate scoring, pruning rules
:feature:tracking       Foreground tracking service, start/stop UI, status
:feature:map            Map of locs, candidates, vehicles, parking
:feature:history        Lists of locs / mode changes
:feature:vehicles       Recurring vehicles
:feature:export         Data export
:feature:settings       Preferences, detection sensitivities
:feature:debug          Debug modes, diagnostics, database explorer
```

The dependency rules, without exceptions (`scripts/check-architecture.py` enforces them):

1. `core.model` ← `domain` ← `core` ← `feature` ← `app`: a package imports its own layer or one further left.
2. A feature imports no other feature and not `core.database` (it reads through `core.data`).
3. `core.model` and `domain` are pure Kotlin: no Android, `R` or `BuildConfig`.
4. In `core`, Compose only in packages with `ui` in their name.
5. No cycles between areas (`core.labels` and `core.labels.ui` are one area).
6. Only `feature.map.maplibre` imports `org.maplibre`.

Android creates `TrackingService`, so it gets its objects from the application through `TrackingHost`
instead of using `app`.

## Current step: one module, target-shaped packages

Splitting into Gradle modules now would cost build setup for little gain.
As a first step halfway there, everything stays in the single `:app` module, but
**packages mirror the target modules exactly**, and the dependency rules above
apply to packages. Moving a package into its own module later is then
mechanical.

```text
app/src/main/java/com/bagelorb/dudepark/
├── app/                DudeParkApplication, AppContainer, MainActivity, navigation (bottom bar, tab graphs, AppTab)
├── domain/
│   ├── detection/      ActivityClasses (class rules), DetectedTrack (class of stops, line pieces and spans), TrackPoint, detectTrack + undetectedTrack, DetectionSettings, TrackSegment, segmentTrack, the criterion (`Segmentation`), the posterior and its dynamic programs (`Posterior`), mergeStationaryPeriods, Statistics (sigmaFromAccuracy, chiSquare2Critical, filterInaccurate)
│   └── labels/         LabelEdits (pure row diffs), LabelDiff, LabelRestore (backup merge rule), Agreement, disagreements
├── core/
│   ├── model/          Loc, ActivityEstimate, ActivityType, ActivityClass, estimateFor, Label, ParkingMark, TimeWindow, TimeFilter
│   ├── database/       DudeParkDatabase, LocEntity/Dao, ActivityEstimateEntity/Dao, LabelEntity/Dao, ParkingMarkDao
│   ├── labels/         LabelEditor (edits in one transaction, undo and redo), LabelActions, LabelEditing, SelectionActions, ui/SelectionActionSheet + EditSnackbar
│   ├── selection/      Selection, SelectionStore (selection and playhead the tabs share, the Map request), MapRequest, MapFocus
│   ├── datasource/     DataSource (own data or an opened export), ViewedData (what the Map and the Timeline read), DataView
│   ├── track/          AnalysedTrack (analyseTrack: one classified track), TrackAnalysis (the shared flow to the tabs)
│   ├── export/         ExportWriter, ExportReader, DataExporter, ImportStore/RoomImportStore
│   ├── activity/       ActivityUpdates (interface) + GoogleActivityUpdates, activityEstimateOf
│   ├── location/       LocationSource (interface) + FusedLocationSource
│   ├── backup/         BackupRefresher (throttle), DatabaseSnapshot, BackupTarget/MediaStoreBackupTarget (+ Android storage adapters), BackupRestorer
│   ├── settings/       SettingsSpec, Settings, SettingsFormat, SettingsMigrations, SettingsRepository + SettingsStore/FileSettingsStore, SettingsDocuments/ContentResolverSettingsDocuments, detectionSettingsOf, timeFilterOf
│   ├── data/           LocRepository, ActivityEstimateRepository, LabelRepository, ParkingMarkRepository (interfaces) + Room-backed implementations
│   └── ui/             Theme, shared composables
└── feature/
    ├── timeline/       TimelineScreen + ViewModel, pure geometry (viewport, lanes, bars, grid, hit test, drags, day summary)
    ├── tracking/       TrackingService + TrackingHost, LocationRecorder, TrackingScreen + ViewModel
    ├── map/            MapScreen + ViewModel, locs → map features
    └── account/        AccountMenuScreen, SettingsScreen + ViewModel, AboutScreen + ViewModel
app/src/test/java/com/bagelorb/dudepark/
├── core/testing/       Fakes: FakeLocationSource, FakeLocRepository, TestClock
└── …                   Tests mirror the main package of the code under test
```

**Built so far (T1–T3, T5):**
- `app`: `DudeParkApplication`, `AppContainer` (database, repository, sources,
  recorder, `TrackingState`, controller; the application is the `TrackingHost`), `ViewModels.kt` (T31: how each ViewModel is built from the container; every dependency is a constructor parameter without a default, so a forgotten one doesn't compile), `MainActivity`, `AppNavigation` (a `Scaffold` with the `BottomBar` and a `NavHost`; it also shows the import banner and switches to the Map when an export opens), one navigation graph per tab (`statusGraph`, `mapGraph`, `timelineGraph`, `accountGraph`: Status holds status and GPS check, Map, Timeline, Account holds the Account menu, Settings, Data and About; `app` is the only place that knows several features) and `AppTab`/`tabForRoute` (the pure tab model).
- `core.model`: `Loc`.
- `core.database`: `DudeParkDatabase` (schema in `app/schemas/`),
  `LocEntity`, `LocDao`.
- `core.data`: `LocRepository` (`save`, `observeAll` oldest first,
  `observeCount`, `observeLatest`) and `RoomLocRepository`.
- `core.location`: `LocationSource` (`lastKnownLoc`, `currentLoc(): LocResult`,
  `locs(intervalMillis)`), `FusedLocationSource` (fused provider; delegates the
  one-shot reads to `GpsLocationSource`, the framework `LocationManager`
  adapter) and `LocationPrerequisites` (permissions and the system location
  switch; Android implementation `AndroidLocationPrerequisites`). `LocResult`
  (`Received`, `PermissionMissing`, `GpsOff`, `NoLoc`) lets adapters report
  platform failures without exceptions or Android types leaking into ViewModels.
- `core.activity` (T5): `ActivityUpdates` (`start(intervalMillis)`, `stop`; the seam that switches Google's activity
  estimates on and off), `GoogleActivityUpdates` (Activity Recognition client + `PendingIntent`) and
  `activityEstimateOf` / `toActivityEstimate` (pure mappers). `app.ActivityEstimateReceiver` (its name is fixed: Play
  services holds `PendingIntent`s for it) stores each result through the `ActivityEstimateRepository` in `AppContainer`. `core.model` gains `ActivityEstimate`/`ActivityType`
  and `estimateFor` (the loc ↔ estimate match); `core.data` gains `ActivityEstimateRepository`
  (`save`, `observeLatest`, `observeAll`).
- `core.ui`: `DudeParkTheme`, activity labels, `ActivityLegend`, `TimeRangeChips` (the time-range chips and date-range picker that the map's Filters sheet and the Timeline share).
- `feature.tracking`: `LocationRecorder` (deep module), `TrackingState`,
  `TrackingService` (hosts the recorder; `TrackingHost` is what it needs from the application), `TrackingController` +
  `ServiceTrackingController`, `TrackingViewModel` + `TrackingScreen` (home),
  `GpsCheckViewModel` + `GpsCheckScreen` (the GPS check). `TrackingScreen` is the Status tab.
- `feature.account` (T7): `AccountMenuScreen` (list of sub-screens; only About so far),
  `AboutViewModel` + `AboutScreen` (T15: key–value overview built by the pure `AboutRows` from `AboutData`;
  *Restore from backup* moved to Account › Data in T14). Uses the repositories' `observeCount` and
  `observeOldest`, `LocationPrerequisites`, `BackupState` (install ID, last backup), `DeviceEnvironment`
  (`core.environment`: model, Android version, Play services, MapLibre version, tiles host, database size)
  and `DatabaseRestore`.

- `domain.detection` (T9, first use): `TrackPoint` (`Single` loc or `Stationary` point) and the pure
  `mergeStationaryPeriods(locs, settings)` (T18, T25: `segmentTrack` into `Stop`, `Move` and `Lone` segments, O(m²) per block: the posterior over all segmentations, then the segmentation that agrees with it, then T12's `bridgePeriods`), `filterInaccurate`, `detectTrack`, and `DetectionSettings`, the parameter object (`core.settings.detectionSettingsOf` builds it from the `detection.*` settings; its accuracy limit is null while *Hide inaccurate locs* is off). `detectTrack` is the pipeline with merging on, `undetectedTrack` with it off; `core.track.analyseTrack` calls one of the two, and takes a `checkCancelled` hook. Depends on `core.model` only.
- `feature.map`: `buildMapFeatures` (pure: `AnalysedTrack` → `MapFeatures`: points,
  time-ordered line, accuracy circles, `CameraTarget` default/single/fit), `MapViewModel`
  (`uiState`: `features`, null until the log is read, `filters` and `logIsEmpty`; the filter state is kept in the
  settings (`map.*`, `detection.*`); takes the `TrackAnalysis`, the viewed `SettingsAccess` and a `Clock`), `MapScreen` (wiring and layout;
  `MapOverlays` has what lies over the map). `feature.map.maplibre` is
  the only place with MapLibre types: `MapHost` (the `MapView`, its lifecycle, style and ornament margins), `MapGestures` (tap
  query and drag selection), `MapCameraDriver` (the only code that moves the camera by itself),
  `MapLayerEffects` and `MapLibreAdapter` (GeoJSON, layers). `MapScreen` sees only the `MapHost` and driver handles and plain values.
- Camera: the pure `MapCamera` decides from one `CameraInput` snapshot: a window (`MapWindowKey`: time range and log) is fitted
  once, then a `MapRequest`, else playback, else follow live moves on top. `MapViewModel` owns it, so what it fitted and where the
  camera was (`CameraPlace`) survive rotation and tab switches. One effect (`MapCameraEffect`) executes its decisions on the driver.
  Other tabs ask through `SelectionStore.requestMap`; the request carries its selection, playhead or place.

- Dashboard controls (T23): `feature.map` gains pure geometry and rules (`TrackGeometry`, `Selections`,
  `Scrubber`, `Overlays`, `AgreementCardValues`, `DetectionSliders`, `LocInspection`) and the Compose parts
  (`ControlBar`, `FiltersSheet`, `AgreementCard`, `DashboardCards`). `MapViewModel` also takes the `SelectionStore`, the
  read-only and tracking flows, `LabelActions` and the compute dispatcher, on which it builds the features once per analysed
  track. `core.selection` has `SelectionStore`; `core.labels` has `LabelActions`
  (`StoredLabelActions`: labels through `LabelEditor`, parking marks through `DataSource.parkingMarks`) and `selectionActions`
  (which buttons to show); `core.backup.EditBackup` backs up after edits.
- `core.settings` (T13): see [settings](settings.md). `AppContainer` creates the one `SettingsRepository`
  (defaults from the `assets/settings/defaults.json` asset, user file `filesDir/settings.json`) and passes it to the map and GPS-check
  ViewModels, the `LocationRecorder` (intervals, read when tracking starts), the `BackupRefresher` (interval, read live) and the Settings screen.
- `TimeFilter` is in `core.model` and `timeFilterOf` / `toSettingValues` in `core.settings`, because the map, the Timeline and
  the export dialog share the choices; `core.selection.MapFocus` is a place and time for the map to show (in a `MapRequest.Place`).
- `feature.timeline` (T17, [spec](../specs/timeline-and-activity-colors.md)): pure geometry in `TimelineViewport` (time → y, scroll, pinch, clamping to [oldest data, now]), `estimateBars` + `visibleIn` (the Activity column), `TimeGrid` (day rules and ticks in the device zone), `TimelineHits` (`trackMarks`, `hitTest`, `visibleSummary`); `TimelineViewModel` (data of the map's time range from the `TrackAnalysis`, built once per analysed track on the compute dispatcher, so it shows an opened export too; scroll and zoom state); `TimelineScreen` (one Canvas with `scrollable` + `transformable`, tap card, *Show on map* asks through the `SelectionStore` and the Timeline graph only switches to the Map tab).
- Activity classes: `core.model.ActivityClass` (every `LabelClass` carries its `activityClass`); `domain.detection` holds
  the class rules (`ActivityClasses`) and `DetectedTrack` (the class of each stop, line piece and `DetectedSpan`, applied
  once per track by `core.track.analyseTrack`, so the Map and the Timeline count the same). The agreement keeps time no detection item covers apart
  from the classes.
- T24 ([spec](../specs/labels-and-dashboard.md)): `core.labels` gained `ui.EditSnackbar`, `SelectionStore` a map request; `feature.timeline` gained `TimelineLanes`, `DaySummary`, `RecordingGaps`, `SpeedSeries`, `TimelineEditing`
  (drag targets, snapping, previews), `CursorReadout`, `TimelineCanvas` (the one Canvas, with its drawing in `TimelineDrawing` and its gestures in `TimelineGestures`), `TimelineHeader` and `TimelineCards`.
- Label editing: each tab's ViewModel holds its own `core.labels.LabelEditing` as `editing`, which the screen calls. It runs
  `LabelActions` in the ViewModel's scope, keeps the edited label selected in `core.selection.SelectionStore` and reports the outcome to that
  screen only.
- `feature.account` (T13): `SettingsScreen` + `SettingsViewModel`, `checkSettingInput` (the dialogs' text → value).
- `core.export` (T14): `ExportWriter` (hand-written streaming writer, `appendJsonString` escape helper), `ExportReader` (→ `ExportReadResult`:
  `Ok`, `NotAnExport`, `TooNew`, `Invalid`), the model (`ExportHeader`, `ExportFile`), `DataExporter` (counts, write to the cache for
  sharing, write to a picked document) and `ImportStore`/`RoomImportStore` (`imported.db`, atomic).
- `core.datasource`: `DataSource` (own or imported: `view`, `open`, `close`, `setUseMySettings`) implements `ViewedData`
  (`locs`, `estimates`, `labels`, `parkingMarks`, `settings`, `readOnly`), which the Map and the Timeline read instead of the
  repositories. `core.export` doesn't depend on it.
  Repositories gained `count(window)` and `readInChunks(window, chunkSize, consume)` (keyset paging on `id`); `core.settings` gained
  `SettingsAccess` (what the tabs write through; `SettingsRepository` and the in-memory copy while viewing implement it).
  The date-range picker is `core.ui.CustomRangeDialog`, because the export dialog in `feature.account` offers it too.
- Shared track analysis (`core.track`): `AppContainer` holds one `TrackAnalysis` over the `DataSource`, on
  `Dispatchers.Default`. Its `view` pairs an `AnalysedTrack` with the settings, labels, parking marks and disagreements that go
  with it: a change of the time range, the log, the export or a detection setting runs `analyseTrack` again (cancelling a run
  that is still going); an edit or another setting doesn't. A pair of settings and a track they don't ask for is held back, and
  `ViewedData.current` (log key and settings in one value)
  keeps one log's data or settings from being shown with another's. It runs only while a tab collects it and forgets
  everything afterwards. `withTrackData` builds each tab's own data once per track.
- `feature.account` (T14): `DataScreen` + `DataViewModel` (Export dialog, Open export, Restore), `ImportBanner` + `ImportBannerViewModel`
  (rendered by `AppNavigation` above the tabs with `AppTab.showsImportedData`), `exportShareIntent` (FileProvider + grant).
  `app`: `MainActivity` (singleTop, `onNewIntent`) hands `importUriOf(intent)` to `DataSource.open`.

Packages that don't exist yet (`datastore`, the other features) are
created when their first feature arrives, not before.

## Data flow (POC)

```text
FusedLocationSource ──locs every 60 s──▶ LocationRecorder ──save──▶ LocRepository ──▶ Room
   (core.location)                         (feature.tracking,          (core.data)             (core.database)
                                            hosted by TrackingService)
                                                                              │ Flow<List<Loc>>
                                                    ┌─────────────────────────┴─────────────┐
                                                    ▼                                       ▼
                                           TrackingViewModel                          MapViewModel
                                           (count, latest loc)                  (points + track line)
```

## When to split into Gradle modules

Do it when one of these happens: the build gets noticeably slow, a package
rule gets broken in review more than once, or a second app/target (e.g. Wear,
iOS via Kotlin Multiplatform) needs to reuse `core`/`domain` code.
