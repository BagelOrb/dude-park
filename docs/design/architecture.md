# Architecture

How the parts fit and the rules that keep them apart. To find the file for a change, use the [code map](code-map.md);
platform and library choices are in [technology](technology.md).

## Principles
- **Android's app architecture:** Compose screens, ViewModels that expose immutable state as `StateFlow`, repositories
  as the source of truth, and detection as pure Kotlin.
- **Deep modules at clean seams** ([coding standards](../development/coding-standards.md)): a small interface with much
  behaviour behind it, and an interface only where something varies (a real adapter and a test fake count).
- **Platform at the edges:** Android, Play Services, Room and MapLibre stay in adapters. What decides something (recording,
  detection, label edits, the camera, the Timeline's geometry) is plain Kotlin, tested on the JVM.
- **Manual dependency injection:** `AppContainer` builds the long-lived objects. No DI framework.

## Packages
One Gradle module (`:app`), sources under `app/src/main/java/com/bagelorb/dudepark/`:

| Package | Holds |
|---------|-------|
| `app` | Application, `AppContainer`, `ViewModels.kt`, the activity, the activity-estimate receiver, one navigation graph per tab, the bottom bar |
| `domain.detection` | the track from locs and estimates: segmentation, bridging, activity classes, spans |
| `domain.classification` | the activity class of each point and piece of a track, and the activity periods |
| `domain.labels` | label edits as row diffs, the backup merge rule, agreement and disagreements |
| `domain.pins` | trips read from the track, and which park pins they add and remove |
| `core.model` | the data types everything speaks: `Loc`, `ActivityEstimate`, `ActivityClass`, `Label`, `ParkingMark`, `ParkPin`, `TimeFilter` |
| `core.data`, `core.database` | repositories (`OwnData`: my own ones together with the settings); Room entities and DAOs behind them |
| `core.datasource` | own data or an opened export |
| `core.track` | the analysed track the Map and the Timeline share |
| `core.selection` | selection, playhead and camera request the tabs share |
| `core.labels` | running label edits, undo; the action sheet (`core.labels.ui`) |
| `core.pins` | keeping the park pins up with the own log |
| `core.settings` | the [settings](settings.md) |
| `core.export`, `core.backup` | the export file and `imported.db`; the backup copy and restore |
| `core.location`, `core.activity` | positions and activity estimates from the platform |
| `core.environment`, `core.ui` | facts about the device; theme and shared composables |
| `feature.tracking` | the Status tab, the GPS check, the recording service |
| `feature.map` | the Map; `feature.map.maplibre` is its map view |
| `feature.timeline` | the Timeline |
| `feature.account` | Account: Settings, Data, About, the banner of an opened export |

Tests mirror these packages; shared fakes and builders are in `core/testing`.

## Dependency rules
`scripts/check-architecture.py` enforces them, without exemptions:

1. `core.model` ← `domain` ← `core` ← `feature` ← `app`: a package imports its own layer or one further left.
2. A feature imports no other feature and not `core.database` (it reads through `core.data`).
3. `core.model` and `domain` are pure Kotlin: no Android, `R` or `BuildConfig`.
4. In `core`, Compose only in packages with `ui` in their name.
5. No cycles between areas (`core.labels` and `core.labels.ui` are one area).
6. Only `feature.map.maplibre` imports `org.maplibre`.

So features meet only in `app`, which wires their callbacks to navigation, and Android creates `TrackingService`, which
gets its objects from the application through `TrackingHost`.

## Data flow
Recording (`TrackingService` hosts the recorder):

```text
LocationSource ──▶ LocationRecorder ──▶ LocRepository ──▶ Room
                        ├──▶ switches ActivityUpdates ──▶ ActivityEstimateReceiver ──▶ ActivityEstimateRepository ──▶ Room
                        ├──▶ ParkPinKeeper ──▶ ParkPinRepository ──▶ Room
                        └──▶ BackupRefresher ──▶ backup copy
```

Showing and editing, on the Map and the Timeline:

```text
own repositories ─┐
                  ├─▶ DataSource ──▶ TrackAnalysis ──▶ MapViewModel ──▶ MapScreen
imported.db ──────┘  (rows, settings)             └──▶ TimelineViewModel ──▶ TimelineScreen
own park pins ──▶ ViewedParkPins ──▶ TrackAnalysis.parkPins ──▶ MapViewModel.overlays

screen ──▶ LabelEditing ──▶ LabelActions ──▶ LabelEditor, parking marks, park pins ──▶ own data only
```

The Status tab and About read the own repositories directly, also while an export is open.

## The shared track
`AppContainer` holds one `TrackAnalysis` over the `DataSource`, so both tabs always show the same track.
- A change of the log, the time range, the export or a setting detection depends on (`detection.*`, and the switches
  *Merge stationary periods* and *Hide inaccurate locs*) runs `analyseTrack` again, off the main thread, and cancels a
  run still going. A label edit or any other setting runs nothing.
- A `TrackView` is consistent: its settings, its log and its track belong together. `ViewedData.current` holds whose log is
  viewed and its settings in one value, and a mismatched pair is held back. So a ViewModel doesn't combine
  `settings.settings` into screen data itself; only the Timeline's range chip uses it, before the first track.
- It runs only while a tab collects it. The start of *Today* and *Last 24 hours* is taken again only when the
  range, the viewed log or `detection.estimateMaxAgeMinutes` changes, or after both tabs have been left.
- The park pins only pass through: they wait for no run, so a long one doesn't hold them back.
- `withTrackData` builds a tab's own data (map features, Timeline lanes) once per track, not on label or layer changes.

## Wiring and state
- `ViewModels.kt` names what each ViewModel gets. A constructor defaults only what production really
  uses, so a forgotten dependency doesn't compile.
- Each ViewModel lives with its back stack entry; a tab keeps its stack while away.
- What tabs share goes through `SelectionStore`: the selection, the playhead, the `MapRequest` that asks the Map to move and the
  Timeline request behind *Show in Timeline*.
- The Map's and the Timeline's ViewModels each have their own `LabelEditing`, so only the screen that edited shows the outcome. While an export is
  open the editor and the parking mark writes refuse.
- Lasting choices are [settings](settings.md) (the Map's filters too); `ViewedData.settings` is a copy in memory while an
  export is open.

## The map and its camera
`MapScreen` uses no MapLibre types: it gets the `MapHost` and camera driver handles and plain values. Everything drawn is
plain data first (`MapFeatures`, `Overlays`), which `MapLibreAdapter` turns into layers. Only `MapCameraDriver` moves the camera. The moves for a
window, a request, playback and follow live are decided by the pure `MapCamera` from one snapshot (`CameraInput`);
`MapViewModel` owns it, so it survives rotation and tab switches. The shift of a tapped place clear of the cards is
separate: `TapShiftEffect`, with the pure `tapShift`. The rules: [ui](ui.md).

## When to split into Gradle modules
When the build gets noticeably slow, a package rule is broken in review more than once, or a second app needs `core` or
`domain`. The packages are shaped for it: a package becomes a module.
