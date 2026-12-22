# Spec: Architecture refactor

**Status:** built (T26–T37) · **Tickets:** T26 [#75](https://github.com/BagelOrb/dude-park/issues/75), T27 [#76](https://github.com/BagelOrb/dude-park/issues/76), T28 [#77](https://github.com/BagelOrb/dude-park/issues/77), T29 [#78](https://github.com/BagelOrb/dude-park/issues/78), T30 [#79](https://github.com/BagelOrb/dude-park/issues/79), T31 [#80](https://github.com/BagelOrb/dude-park/issues/80), T32 [#81](https://github.com/BagelOrb/dude-park/issues/81), T33 [#82](https://github.com/BagelOrb/dude-park/issues/82), T34 [#83](https://github.com/BagelOrb/dude-park/issues/83), T35 [#84](https://github.com/BagelOrb/dude-park/issues/84), T35b [#85](https://github.com/BagelOrb/dude-park/issues/85), T36 [#86](https://github.com/BagelOrb/dude-park/issues/86), T37 [#87](https://github.com/BagelOrb/dude-park/issues/87)

## Goal
Make a new feature cheap to add: one place per rule, one route from the log to the screens, layer rules short enough to
remember, and files small enough to read whole. Behaviour stays as it is, except for the [list below](#behaviour-changes).

## Out of scope
Caching finished stretches, background detection, storing detection results, adaptive GPS, Gradle modules, a DI framework,
database or export format changes, automating `versions.md`.

## Target structure
```text
app/        Application, AppContainer, ViewModels.kt, activity, receiver, one navigation graph per tab, BottomBar
domain/     detection (+ ActivityClasses, DetectedTrack), labels
core/       model (+ ActivityClass, TimeFilter), selection, datasource, track, labels (+ labels/ui), ui,
            data, database, settings, export, backup, activity, location, environment
feature/    map (+ map/maplibre), timeline, tracking, account
```

**Dependency rules** (T29, enforced by `scripts/check-architecture.py`, no exemptions):
1. `core.model` ← `domain` ← `core` ← `feature` ← `app`: a package imports its own layer or one further left.
2. A feature imports no other feature and not `core.database`.
3. `core.model` and `domain` are pure Kotlin (no Android, `R`, `BuildConfig`).
4. In `core`, Compose only in packages with `ui` in their name.
5. No cycles between areas (`core.labels` and `core.labels.ui` are one area).
6. Only `feature.map.maplibre` imports `org.maplibre` (T33).

## Camera rules
Every move stays an instant `moveCamera`. Today the rules are separate `LaunchedEffect`s in `MapScreen`, and the later
effect wins. After T34, one pure class decides.

| Trigger | Today | New (T34) |
|---|---|---|
| Sheet opens or closes, map resizes | Bottom padding changes, picture stays | Same (the driver) |
| First features of a time range | Fit once per filter; an empty log gets the default view once | Once per filter **and viewed log**, remembered across rotation and tabs |
| *Show on map* for a loc or stop (Timeline card) | Centre at street zoom, follow off | `MapRequest.Place` |
| *Show on map* (action sheet), *Zoom to selection* | Selection's track; only *Show on map* falls back to the playhead | `MapRequest.ShowSelection` |
| Previous / next | Centre on the playhead, zoom kept | `MapRequest.ShowPlayhead` |
| Playing | Centre on the cursor each frame | Same; beats follow live |
| Tracking and following | Centre on the newest loc, zoom kept | Same; lowest priority, applied after a fit |
| Tap that selects | Shift clear of the cards; follow off only if shifted | Same shift; follow always off |
| Finger pan, drag selection | User's own; follow off | Same |

**Priority:** a new window is fitted first; then one of request, playback, follow live (in that order) moves on top of it.
A request waits until the features are those of the chosen time range. A request that has a target stops follow and playback.

## Behaviour changes
Nothing else may change. Each PR names the ones it brings.
1. (T26) Timeline stop marks ignore Unknown votes, so a stop's class matches the Map's and the spans'.
2. (T27) Tapping the tracking notification uses the launcher intent: it brings the existing task forward.
3. (T29) Toggling *Hide inaccurate locs* counts as a detection change: the agreement card shows "82 % → 88 %".
4. (T32) The Timeline's range chip changes together with its data (today the chip flips first).
5. (T32) Labelling during a detection run no longer restarts it on the Map; a write that leaves the window's data
   unchanged no longer triggers detection on the Timeline.
6. (T32) Switching between Map and Timeline reuses the analysis, so the start of *Today* or *Last 24 hours* refreshes only
   after both tabs have been away.
7. (T34) Returning to the Map tab or rotating keeps the camera, the tap card, the tapped parking mark and the Filters
   sheet; a place asked for by the Timeline survives rotation.
8. (T34) Opening or closing an export always refits.
9. (T34) A request beats follow live and stops playback; a fit while following fits and then centres on the newest loc;
   playback beats follow live.
10. (T34) A tap that selects always turns follow off.
11. (T34) A loc or stop selected on the Timeline shows its card on the Map.
12. (T34) *Zoom to selection* on a selection without track goes to the playhead; a request without any target is dropped.
13. (T34) Dragging the scrubber handles closes an open tap card, which now follows the selection.
14. (T34) An open tap card also closes when its dot changes kind or disappears: the newest loc absorbed into a stop while
    tracking, or merging or *Hide inaccurate locs* switched. Before, it stayed with its old numbers.
15. (T29) Changing the accuracy limit while *Hide inaccurate locs* is off no longer recomputes anything.
16. (T32) On the Timeline, labels, disagreements and the day summary arrive together with the data; *Today* follows a
    change of the device's time zone.
17. (T34) Follow live also recentres when something else the camera decides from changes; *Zoom to selection* marks the
    time range as fitted.
18. (T34 follow-up) Leaving the Map during a fling keeps the view on screen; a tapped parking mark belongs to the log it
    was tapped in.

## Tickets
Rules for all of them:
- One PR each, test-first, with the checks and docs of [workflow](../development/workflow.md). Update the code map (with its
  *Surprises* and recipes), [architecture](../design/architecture.md) and this spec's status.
- **Data:** no change to database schema (`app/schemas/`), export JSON, settings keys or their file, or manifest component names.
- **detekt baseline:** entries are keyed by file name and code text, so moving or editing an old finding makes it "new".
  Fix it (wrap the line, split the function) or `@Suppress` it with a reason, and delete the stale entry. Never add one.
- Paths below are under `com.bagelorb.dudepark`.

| Ticket | Blocked by | Can run beside |
|---|---|---|
| T26 | — | T27 |
| T27 | — | T26, T28 |
| T28 | T26 | T27 |
| T29 | T26, T27, T28 | — |
| T30 | T29 | **no other branch may be open** |
| T31 → T32 | T30 → T31 | T33 |
| T33 | T30 | T31, T32 |
| T34 | T32, T33 | T35b (small overlap in `TimelineScreen`) |
| T35 | T31, T34 | T35b, T36 |
| T35b | T32 | T33–T36 |
| T36 | T32, T34 | T35, T35b |
| T37 | all | — |

### T26: Activity classes
*Built.*

`LabelClass` stays four values (Unknown can't be a label), each carrying its class.

```kotlin
// core/model/ActivityClass.kt (declaration order = tie-break order; never rename values: map filters use the names)
enum class ActivityClass { VEHICLE, BICYCLE, ON_FOOT, STILL, UNKNOWN }
// core/model/Label.kt (names are stored in Room and the export)
enum class LabelClass(val activityClass: ActivityClass) { VEHICLE(ActivityClass.VEHICLE), /* … */ }
// domain/detection/TrackPoint.kt: interface member, replaces the extension; Single: endTime = time
sealed interface TrackPoint { val time: Instant; val endTime: Instant }
// domain/labels/Agreement.kt
data class AgreementResult(
    private val detected: Map<LabelClass, Map<ActivityClass, Long>>,
    private val notCovered: Map<LabelClass, Long>,
) {
    fun millis(label: LabelClass, detected: ActivityClass): Long
    fun notCoveredMillis(label: LabelClass): Long
    // the totals stay; agreeingMillis = sum of millis(it, it.activityClass)
}
```
Changes:
- `core/ui/ActivityClass.kt`: the enum → `core.model`; `activityClass()` (both), `intervalClass`, `argmaxClass` →
  `domain/detection/ActivityClasses.kt`, bodies unchanged.
- `core/labels/DetectedTrack.kt` → `domain/detection/DetectedTrack.kt`, with `DetectedSpan(startMillis, endMillis,
  activityClass)` moved into it from `Agreement.kt`. Its functions keep their signatures.
- Delete `Detected`, `ActivityClass.detected()`, and `matchedTo` in `TimelineHits` (use `matchedAt`). Not covered becomes a
  separate number.
- `trackMarks` classes a stop with `stopClass` (change 1); it must keep sorting the estimates first.
- Every `ActivityClass.valueOf(x.name)` for a label → `x.activityClass` (`TimelineScreen`, `TimelineHeader`,
  `TimelineCanvas`, `MapLibreAdapter`, `AgreementCard`, `SelectionActionSheet`, `EditSnackbar`). `AgreementCard` loops over
  `ActivityClass.entries` plus one not-covered column, same order. `Disagreements`: differs when not `UNKNOWN` and not
  `label.labelClass.activityClass`. `DaySummary` and `CursorReadout` use `ActivityClass`.
- In `check-architecture.py`, drop `domain.detection` from `core.labels` in `CORE_USING_DOMAIN`, with a refusal test.

Constraints: `LabelClass.valueOf` in `LabelEntity.toModel` and the export reader keeps working; `domain.labels` may import
`domain.detection`, never the reverse.
Tests: move the rule tests and `DetectedTrackTest` to `domain/detection`; add: `LabelClass` names are the four stored strings
and map to the `ActivityClass` of the same name; agreement keeps Unknown and not covered apart; a stop of mostly TILTING with
some STILL is Still on the Timeline (red first).
Done when: `Detected` is gone and Map and Timeline agree on a stop's class.

### T27: No dependency on `app`
```kotlin
// feature/tracking
/** What [TrackingService] needs. The `Application` implements it, because Android creates the service. */
interface TrackingHost { val trackingState: TrackingState; val locationRecorder: LocationRecorder }
```
- `DudeParkApplication : Application(), TrackingHost`, delegating to the container. `TrackingService` casts `application as
  TrackingHost`.
- The notification's content intent is `packageManager.getLaunchIntentForPackage(packageName)` instead of
  `Intent(this, MainActivity::class.java)`; none if null (change 2).
- `ActivityEstimateReceiver` **keeps its name and package** (Play services holds `PendingIntent`s for it, also across
  updates). It shrinks to parse, `goAsync`, save. The parsing moves to `core.activity` as
  `fun activityEstimateOf(intent: Intent): ActivityEstimate?`. Say in its KDoc why the name is fixed.
- `TrackGeometry.trackSlice`: replace both `cursorAt(…)!!` by a private `positionAt(points, time): GeoPoint` for a non-empty
  list, which `cursorAt` also calls.
- `check-architecture.py`: delete `KNOWN`, its `continue` and its test.

Tests: `ManifestTest` asserts the application, activity, receiver and service names as **string literals**. A Robolectric
service test with a fake `TrackingHost` application (Stop on a fresh instance; a refused foreground start sets
`PermissionRevoked`), and one case with the real `DudeParkApplication` (a wrong cast only fails at runtime).
Done when: nothing outside `app` imports `app`.

### T28: Label editing once
*Built.*

```kotlin
// core/labels
interface LabelActions {  // the suspend functions of today's class, same signatures
}
class StoredLabelActions(editor: LabelEditor, parkingMarks: ParkingMarkRepository, afterEdit: () -> Unit) : LabelActions

/** A screen's edits of the shared selection; one per ViewModel, so only that screen shows the outcome. */
class LabelEditing(private val actions: LabelActions, private val selections: SelectionStore, private val scope: CoroutineScope) {
    val outcomes: SharedFlow<EditOutcome>   // extraBufferCapacity = 8
    fun assign(labelClass: LabelClass, note: String?); fun clearLabel(); fun markParking()
    fun split(labelId: Long, atMillis: Long); fun merge(labelId: Long, direction: MergeDirection)
    fun resize(label: Label, startMillis: Long, endMillis: Long)
    fun moveBoundary(before: Label, after: Label, atMillis: Long)
    fun deleteParkingMark(mark: ParkingMark); fun undo(undo: Undo)
}
```
- Both ViewModels expose `val editing = LabelEditing(actions, selections, viewModelScope)`; screens pass
  `viewModel.editing` to the sheet's `sheetCallbacks` (`core.labels.ui`), which wires its buttons. No pass-through methods, no `edits`, `editSelection` or `edit` left.
- `resize` and `moveBoundary` take over `TimelineViewModel`'s reselection logic.
- `actions` becomes non-null everywhere (no default), so `actionsFor` passes `state.readOnly` alone. Add `FakeLabelActions`
  to `core/testing`.

Constraints: edits and undo still run in `viewModelScope`; `undo` emits no outcome.
Tests: new `LabelEditingTest` on fakes takes over most of both `*EditsTest` files; the Room cases stay in `LabelActionsTest`.
Done when: an edit kind is added in `core.labels` and the sheet only.

### T29: Packages and layer rules
*Built.* Mostly moves.
- New `core.datasource`: `DataSource`, `DataView`, `ImportInfo`, `OpenResult` and
  ```kotlin
  /** The data the Map and the Timeline show: the user's own, or an opened export. */
  interface ViewedData {
      val fixes: LocationFixRepository      // `locs` after T30
      val estimates: ActivityEstimateRepository
      val labels: LabelRepository
      val parkingMarks: ParkingMarkRepository
      val settings: SettingsAccess
      val readOnly: Flow<Boolean>           // replaces the two `view.map { … }` in AppContainer
  }
  ```
  `DataSource` implements it. `ImportStore`, `ImportedLog` and the file format stay in `core.export`, which must not import
  `core.datasource` (also not for a KDoc link).
- New `core.selection`: `Selection`, `SelectionKind`, `SelectionStore`, `MapFocus` (from `core.model`). The editing classes
  and `ui/` stay in `core.labels`.
- `TimeFilter` (the sealed type and `startOfDay`) → `core.model`; `timeFilterOf`, `toSettingValues` stay in `core.settings`.
- `DetectionSettings.from` → `fun detectionSettingsOf(settings: Settings)` in `core.settings`, with `significanceFraction`.
  `domain` then imports only `core.model` and `domain`.
- `DetectionSettings.accuracyLimitMeters: Float?`, null when `map.hideInaccurate` is off (change 3). Then:
  ```kotlin
  fun detectTrack(fixes, estimates, settings, checkCancelled = {}): List<TrackPoint>
  /** Every counted loc as its own point: the track with merging off. */
  fun undetectedTrack(fixes, settings, checkCancelled = {}): List<TrackPoint>
  fun filterInaccurate(fixes: List<LocationFix>, limit: Float?): List<LocationFix>   // null keeps all
  ```
  The caller picks by `map.mergeStationary`. Both flags leave `detectTrack`; `hideInaccurate` also leaves `TrackKey`,
  `Tuning` and `timelineData` (`TrackKey` and `Tuning` keep `mergeStationary`, to pick the function).
- **Hide inaccurate stays a detection input:** hidden locs are still passed to the merge as bridging evidence
  ([segmentation](track-segmentation.md): *Which locs are fitted*). Don't filter before detection.
- `check-architecture.py` gets rules 1–5: replace `DOMAIN_MAY_USE` and `CORE_USING_DOMAIN` by the layer order
  `["core.model", "domain", "core", "feature", "app"]`, with one accepted and one refused test per rule.

Tests: move tests with their classes; `detectionSettingsOf` gives a null limit with hiding off; rewrite `DetectTrackTest`.
Glossary: update the code names (`Selection`).
Done when: the script enforces the layers and has no list of exceptions.

### T30: Rename fix to loc
*Built.*

| Now | New |
|---|---|
| `LocationFix`, `LocationFixRepository`, `LocationFixEntity`, `LocationFixDao` (and `Room…`, `Fake…`) | `Loc`, `LocRepository`, `LocEntity`, `LocDao` |
| `FixResult.Fix` / `.NoFix` | `LocResult.Received` / `.NoLoc` |
| `FixPoint` (a loc or a stop on the map) | `MapPoint` |
| `FIX_INTERVAL_SECONDS` | `LOC_INTERVAL_SECONDS` |
| `fixes`, `currentFix`, `lastKnownFix`, `fixCount`, `onFixSaved`, … | `locs`, `currentLoc`, `lastKnownLoc`, `locCount`, `onLocSaved`, … |

Map layer ids `fix-*`, string resource names, tests and KDoc are free to rename. **Must not change:**
`tableName = "location_fix"`, column names, SQL text, `app/schemas/*` and the entity property names (Room records them);
the JSON key `"fixes"` in writer and reader, and error details such as `fixes[0]`; `"tracking.fixIntervalSeconds"` and the
`setting_tracking_fixIntervalSeconds_*` strings, looked up by key; the JSON keys in `scripts/segmentation/`.

Traps: replace whole identifiers from a reviewed list, never `fix` → `loc` blindly (`fixed`, `prefix`, `suffix`); review every
changed line with a string literal; baseline entries with renamed signatures: fix those findings, so the baseline only
shrinks. Where the finding is a parameter list (removed with `factory()` in T31, or a class's dependencies) or the SQL text,
the entry takes the new names instead. About 127 files change.
Tests first: a literal version-2 export reads, and the writer emits `"fixes"`. `MigrationTest` passes unchanged;
`git diff --exit-code app/schemas` after a build.
Also: add a decision log row that exports keep the key `fixes` (writing `locs` needs a format version older apps refuse, for
no user benefit); update the glossary.
Done when: no identifier calls a position reading a fix, and the persisted strings are unchanged.

### T31: Explicit wiring
*Built.*

- New `app/ViewModels.kt`: one extension per ViewModel (`fun AppContainer.mapViewModel() = MapViewModel(…)`), used as
  `viewModel { container.mapViewModel() }`. Delete all `factory()` functions. `MapSources` and `TimelineSources` are built
  there too, not in `AppContainer`.
- Required instead of defaulted: every dependency of `MapViewModel`, `TimelineViewModel`, `MapSources`, `TimelineSources`
  (except `onCheckpoint`); `StoredLabelActions.afterEdit`, `LabelEditor.readOnly`, `DataSource.onViewChanged`,
  `BackupRestorer.replacing`, `SnapshotBackup.beforeSnapshot`, `SettingsRepository.mirror`, `ImportedLog.onClose`.
  `TimelineSources.labels` is no longer nullable. Forgetting one silently loses
  undo clearing, read-only protection or backups.
- `NoLabels`, `NoParkingMarks`, `SettingsMirror.None` → `core/testing`, with test builders that supply defaults.
- Keep defaults that are the real production value (`Dispatchers.IO`, migration steps, `checkCancelled = {}`).

Constraints: the same scopes, clocks (`Clock.systemDefaultZone()` for Map and Timeline, `container.clock` for the GPS check)
and dispatchers (`Dispatchers.Default` for both tabs) as today; ViewModels stay scoped to their back stack entry.
Done when: a new dependency is a constructor parameter plus one line in `ViewModels.kt`, and a forgotten one doesn't compile.

### T32: Shared track analysis
*Built.*

New `core.track`: `AnalysedTrack.kt` (pure) and `TrackAnalysis.kt` (flow). `ViewedData` gains
`val current: StateFlow<Current>`, `data class Current(val logKey: Any?, val settings: Settings)` (`logKey` null: own data;
otherwise a value that is new per opened export), so no one sees one log with the other's settings.

```kotlin
data class AnalysedPoint(val point: TrackPoint, val activityClass: ActivityClass, val estimate: ActivityEstimate?) // estimate at its start
data class Tuning(val detection: DetectionSettings, val mergeStationary: Boolean)
fun tuningOf(settings: Settings): Tuning
/** [locs] and [estimates] are sorted by time. */
data class TrackLog(val source: Any?, val time: TimeFilter, val window: TimeWindow, val locs: List<Loc>, val estimates: List<ActivityEstimate>)
/** Compared by identity: a new instance is a new detection run. */
class AnalysedTrack(val log: TrackLog, val tuning: Tuning, val points: List<AnalysedPoint>, val pieces: List<TrackPiece>, val spans: List<DetectedSpan>)
fun analyseTrack(log: TrackLog, tuning: Tuning, checkCancelled: () -> Unit = {}): AnalysedTrack
/** One consistent moment: [settings] ask for exactly this [track]. */
data class TrackView(val track: AnalysedTrack, val settings: Settings, val labels: List<Label>, val parkingMarks: List<ParkingMark>,
    val disagreements: List<Stretch>, val logIsEmpty: Boolean)
class TrackAnalysis(data: ViewedData, clock: Clock, scope: CoroutineScope,
    analyse: (TrackLog, Tuning, () -> Unit) -> AnalysedTrack = ::analyseTrack) { val view: StateFlow<TrackView?> }
/** A screen's own data per track, reused while only labels or settings change. */
fun <T> Flow<TrackView>.withTrackData(build: suspend (AnalysedTrack) -> T): Flow<Pair<TrackView, T>>
```
The flow:
1. `current → (logKey, timeFilterOf, estimateMaxAge)`, `distinctUntilChanged().flatMapLatest` → window from `clock`.
2. Log = locs and estimates of the window, sorted, `distinctUntilChanged`; `track = combine(log, tuning).mapLatest`
   calling `analyse` with `ensureActive` as `checkCancelled`. The transform calls `yield()` first: `mapLatest` starts it on
   the thread that brings the next input, so a run that never suspends could not be cancelled (`withTrackData` the same).
   `tuning` only passes a `current` with this chain's log key, time range and estimate max age, so no run starts for the others.
3. Combine the track with labels, parking marks and "is the log empty" (outside `mapLatest`, so an edit cancels nothing),
   then with `current`.
4. **Filter** out every view whose `track.tuning`, `log.time` or `log.source` is not what that `current` asks for (else new
   settings show an old track), or whose `current` has a log key that is no longer the viewed one. `DataSource` keeps the log
   and its in-memory settings in one state, and its repositories' flows follow `current`'s key, so the key is published
   before the rows change.
5. `stateIn(scope, WhileSubscribed(stopTimeoutMillis = 0, replayExpirationMillis = 0), null)`: ViewModels already hold 5 s.

`withTrackData` builds per new `track` instance (cancelling an overtaken build), and pairs a result only with a view of the
same instance.

Adoption:
- `AppContainer` holds one `TrackAnalysis(dataSource, SystemZoneClock, CoroutineScope(SupervisorJob() +
  Dispatchers.Default))`. Not `container.clock` (UTC would shift *Today*). `SystemZoneClock` (new, `core.model`) is a `Clock`
  that reads `ZoneId.systemDefault()` on each call, because `Clock.systemDefaultZone()` would keep the zone for the life of the
  app. Both ViewModels get it too.
- Both ViewModels take a required `compute: CoroutineDispatcher` (`ViewModels.kt` passes `Dispatchers.Default`, tests
  `Unconfined`). `withTrackData` and every derived flow (features, `timelineData`, agreement, day summary) run with
  `flowOn(compute)`, never on Main.
- `analyseTrack` calls `detectTrack` or `undetectedTrack`, then `classifyTrack` (also how tests analyse a hand-made
  track) classes each point once (stop: `stopClass`; loc of a Move:
  the Move's; else `matchedAt`), with `trackPieces` and `spansOfTrack`.
- `buildMapFeatures(track, checkCancelled)` only does geometry. `trackMarks` takes `List<AnalysedPoint>`.
- Delete `MapSources`, `TimelineSources`, `Log`, `Ground`, `TrackKey`, the cache, `detectionSpans` and both ViewModels'
  repositories.

Traps: a ViewModel doesn't combine `settings.settings` into screen data again (mixed states return); only the chip may use
it, while `view` is null. `tick()` runs only for a new track, or labelling moves "now".
`timelineRequest` must still wait for the first loaded data. A settings or labels change must not rebuild map features.
Tests: `AnalyseTrackTest` (takes the span cases); `TrackAnalysisTest`: an overtaken run is cancelled, a label or layer change
keeps the `track` instance, time, log and settings are never mispaired, two collectors cause one run, it resets after the
last leaves, it follows opening and closing an export. `MapViewModelRecomputeTest` moves there and `onCheckpoint` goes.
ViewModel tests use a `testTrackAnalysis` helper on `Dispatchers.Unconfined`.
Done when: `detectTrack` has one caller.

### T33: MapScreen by function
*Built.*

Move only: the camera code stays together, its behaviour unchanged.

| File (`feature/map/`) | Content |
|---|---|
| `MapScreen.kt` | wiring, layout |
| `maplibre/MapCameraEffects.kt` | the camera effects, *Zoom to selection* and the tap shift |
| `maplibre/MapHost.kt` | view, lifecycle, style, ornament margins |
| `maplibre/MapGestures.kt` | tap query, drag selection |
| `maplibre/MapLayerEffects.kt` | the layer effects |
| `maplibre/MapLibreAdapter.kt` | layers (moved) |
| `MapOverlays.kt` | top cards, legend, sheet, empty card |
| `DashboardCards.kt` | gains `TapCard` |
| `ControlBar.kt` | gains the playback ticker (`PlaybackTicker`) |
| `Selections.kt` | gains a pure "hit ids → tap result" (test it: parking mark > dot > line) |

`check-architecture.py`: `org.maplibre.` only in package `feature.map.maplibre` (rule 6, with tests). So the package's API to
`MapScreen` uses no MapLibre types: the camera
effects take the `MapHost` handle and plain values (`GeoPoint`, `CameraTarget`), the view model and the screen's states, and
a tap reports a `GeoPoint`. T34 replaces those effects. The effects keep their order among the camera effects and among the
layer effects; the layer effects now all come after the camera effects (they touch different things).
Traps: the baseline's `SpreadOperator` entry moves file. Keep the two-frame wait before the tap shift, and re-enabling
gestures after a drag.
Done when: `MapScreen.kt` imports no `org.maplibre`.

### T34: Map camera
*Built.*

```kotlin
// core/selection
sealed interface MapRequest {                    // plain classes: each request is new, and mapShown compares identity
    class Place(val focus: MapFocus) : MapRequest
    class ShowSelection(val selection: Selection?, val playheadMillis: Long?) : MapRequest
    class ShowPlayhead(val timeMillis: Long) : MapRequest
}
// core/track: TrackAnalysis.currentLog, the key of the log viewed now
// SelectionStore: val mapRequest: StateFlow<MapRequest?>; requestMap(request); mapShown(request) = compareAndSet(request, null)

// feature/map/MapCamera.kt (absorbs CameraAction.kt)
data class MapWindowKey(val time: TimeFilter, val log: Any?)
data class CameraInput(val window: MapWindowKey?, val windowIsCurrent: Boolean, val overview: CameraTarget,
    val points: List<MapPoint>, val cursor: GeoPoint?, val playing: Boolean, val follow: GeoPoint?, val request: MapRequest?)
sealed interface CameraMove { data class Show(val target: CameraTarget); data class Centre(val on: GeoPoint) } // Centre keeps zoom
data class CameraStep(val moves: List<CameraMove>, val handled: MapRequest? = null, val taken: Boolean = false)
class MapCamera {
    var place: CameraPlace? = null               // lat, lon, zoom, bearing, tilt as last seen
    fun next(input: CameraInput): CameraStep     // the fit (today's rules, per window), then request ?: cursor if playing ?: follow
}
// feature/map/maplibre
class MapCameraDriver { setBottomPadding(px); restore(place); savePlaces(save); execute(move); keepClear(at, covered, topCovered, margin) }
```
- Requests carry their data, so none is handled with a stale selection or playhead. They are part of `MapControls`.
- `windowIsCurrent` compares the features' log key and time filter with the current ones. `next` handles a request only then; one with a target sets `taken` and marks the window fitted; one without
  is `handled` but not `taken`.
- `MapViewModel` owns `camera` and gets `requestHandled(step)`: **first** stop follow and playback (if `taken`), **then** clear
  the request, or a state in between recentres on the newest loc.
- `MapCameraEffects.kt` goes. One effect (`feature/map/MapCameraEffect.kt`): `setBottomPadding`, once per new map restore `place` (padding
  first: the saved target is the middle of the uncovered map) and start saving it (`savePlaces`: after own moves and on idle; also before the map is paused, ending a fling), then
  `next`, execute, `requestHandled`. A change of the padding alone moves nothing else. It waits for a loaded style and a view with a size.
  The tap shift stays its own effect.
- `MapUiState` carries the `MapWindowKey` of its features (from `track.log`), so key and features never mismatch.
- The tap card is derived: the point with the selection's kind (`LOC` or `STOP`) and `startMillis`; the `tapped` state goes.
  Tapped parking mark (with the log it was tapped in) and Filters sheet:
  `rememberSaveable`.
- `AppNavigation.mapFocus` goes: the Timeline card sends `Place` through `TimelineViewModel`; the screen callbacks only switch
  tabs. `handledCameraRequest` and `MapControls.cameraRequest` go.

Tests (`MapCameraTest`, plain JVM): the `CameraActionTest` cases; the same filter with another log refits; a null window does
nothing; each request (waiting for the window, no target, zoom kept); priority pairwise; fit then follow; a second `next`
gives no fit; `requestHandled` order; an old request doesn't clear a newer one; a stop that grows keeps its card.
List in the PR what JVM tests can't catch: restoring the padding, saving `place` on idle and after own moves (never on
dispose), fitting before layout. Don't add them to `TODO.md`.
Also: `ui.md`, decision log, remove the TODO item on camera and selected dot lost on rotation.
Done when: `moveCamera` is called only in the driver.

### T35: Navigation files
*Built.*

One `NavGraphBuilder.xxxGraph(container, navController)` per tab in `app/`, plus `BottomBar`; `AppNavigation` keeps the
scaffold, the import banner and the switch to the Map on opening an export. No behaviour change: keep `saveState`,
`restoreState` and the structure that stops the map being recreated when the banner appears.
Done when: a new screen touches one graph file (besides its route and tab in `AppTabs.kt` and, with a ViewModel, `ViewModels.kt`).

### T35b: Timeline files
*Built.*

No behaviour change.
- `TimelineCanvas.kt` → `TimelineGestures.kt` (pointer code, `editGestures`), `TimelineDrawing.kt`, and a `TimelineFrame`
  holding viewport, layout, colours, texts (with the class names and the speed axis's text) and strokes (which also shortens
  `drawLabel`'s parameter list). It is built inside the draw lambda, so the drag is still read while drawing only.
- `TimelineContent` → header, lanes and bottom sheet/card composables; `tapped` and `cursor` stay in the parent.

Trap: don't change `pointerInput` keys; a new key cancels a gesture in progress.
Done when: the existing Timeline tests pass and the big baseline entries of these files are gone.

### T36: Typed settings
*Built.*

```kotlin
class SettingKey<T>(val name: String)
object SettingKeys { val MAP_SHOW_LABELS = SettingKey<Boolean>("map.showLabels") /* … */; const val MAP_PREFIX = "map." }
class Settings { operator fun <T> get(key: SettingKey<T>): T }   // a member: nothing to import
fun <T> SettingsAccess.set(key: SettingKey<T>, value: T): Boolean
```
- The string/`Any?` API stays for the generic Settings screen, the file format and multi-key `update`; the typed reads by
  name (`int("…")`, `bool("…")`, …) go.
- `setDetection(key: String, value: Any)` → `setDetection(slider: DetectionSlider, position: Float)` (it calls
  `slider.value(position)`).
- `MapLayers` wraps a `Set<MapLayer>` built from `MapLayer.entries`; the second list in `mapLayersOf` goes.

Constraint: key strings unchanged.
Tests: every `SettingKeys` entry exists in `defaults.json` with the matching type, and every setting of the file has one
(the code reads them all).
Done when: reading a setting with the wrong type doesn't compile.

### T37: Documentation
*Built.*

`architecture.md` by subject (replace *Built so far* and the module wishlist's stale parts) matching the structure above;
ticket numbers out of KDoc and comments; home `README.md` says what the app does now; remove TODO items done here.
Done when: a search for `\bT[0-9]+\b` in `app/src` finds nothing, and no page in `docs/design`, `docs/development` or the
glossary describes a removed type.

## Done when
All tickets are merged, the dependency rules pass without exemptions, and only the listed behaviour changes are visible.
