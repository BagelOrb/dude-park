# Code map

Where to look first. Open only the row you need; each file starts with KDoc that says what it does. How the parts fit:
[architecture](architecture.md). Paths are under `app/src/main/java/com/bagelorb/dudepark/`, tests mirror them under
`app/src/test/`. The links are checked by `scripts/lint.sh`. Add a row for a new entry point, not for every file.

| To change… | Open |
|------------|------|
| **Recording** |  |
| What is recorded, how often | [`LocationRecorder`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/LocationRecorder.kt) |
| The foreground service and its notification | [`TrackingService`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingService.kt), [`TrackingNotifications`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingNotifications.kt); what it gets from the application: [`TrackingHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingHost.kt) |
| How a position is obtained | [`FusedLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/FusedLocationSource.kt) (tracking), [`GpsLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/GpsLocationSource.kt) (GPS check) |
| Activity estimates coming in | [`GoogleActivityUpdates`](../../app/src/main/java/com/bagelorb/dudepark/core/activity/GoogleActivityUpdates.kt) → [`ActivityEstimateReceiver`](../../app/src/main/java/com/bagelorb/dudepark/app/ActivityEstimateReceiver.kt) |
| Status tab, GPS check | [`TrackingScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingScreen.kt), [`GpsCheckScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/GpsCheckScreen.kt); their `…ViewModel`s beside them |
| **Detection and labels** |  |
| Stops, moves, merging, outliers | [`TrackDetection`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/TrackDetection.kt), from there [`TrackSegmentation`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/TrackSegmentation.kt) and [`StationaryPeriods`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/StationaryPeriods.kt) |
| Activity periods from the evidence (not used by the screens yet) | [`ClassifyActivity`](../../app/src/main/java/com/bagelorb/dudepark/domain/classification/ClassifyActivity.kt), settings by [`ClassificationSettingsOf`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/ClassificationSettingsOf.kt) |
| What detection takes from the settings | [`DetectionSettingsOf`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/DetectionSettingsOf.kt) |
| The activity class of a stop or a line piece | [`ActivityClasses`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/ActivityClasses.kt) (class rules), [`DetectedTrack`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/DetectedTrack.kt) (stops, pieces, spans) |
| When detection runs, what both tabs get | [`TrackAnalysis`](../../app/src/main/java/com/bagelorb/dudepark/core/track/TrackAnalysis.kt); one run: [`AnalysedTrack`](../../app/src/main/java/com/bagelorb/dudepark/core/track/AnalysedTrack.kt) |
| What a label edit does (assign, split, merge) | [`LabelEdits`](../../app/src/main/java/com/bagelorb/dudepark/domain/labels/LabelEdits.kt); transaction and undo: [`LabelEditor`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelEditor.kt) |
| Running an edit from a screen (outcome, reselection, parking marks) | [`LabelEditing`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelEditing.kt); on the stored data: [`LabelActions`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelActions.kt) |
| The action sheet and its Undo snackbar | [`SelectionActions`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/SelectionActions.kt) (which buttons), [`SelectionActionSheet`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/ui/SelectionActionSheet.kt), [`EditSnackbar`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/ui/EditSnackbar.kt) |
| Agreement between labels and detection | [`Agreement`](../../app/src/main/java/com/bagelorb/dudepark/domain/labels/Agreement.kt), [`Disagreements`](../../app/src/main/java/com/bagelorb/dudepark/domain/labels/Disagreements.kt); the card: [`AgreementCard`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/AgreementCard.kt) |
| When a park pin comes and goes | [`Trips`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/Trips.kt) (where a drive or ride began and ended), [`PinChanges`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/PinChanges.kt); when it looks: [`ParkPinKeeper`](../../app/src/main/java/com/bagelorb/dudepark/core/pins/ParkPinKeeper.kt) |
| **Map** (`feature/map`) |  |
| State, filters, playback, previous/next | [`MapViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapViewModel.kt) |
| What is drawn, as plain data | [`MapFeatures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapFeatures.kt), [`Overlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Overlays.kt) |
| How it is drawn (layers, colours) | [`MapLibreAdapter`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLibreAdapter.kt), fed by [`MapLayerEffects`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLayerEffects.kt) |
| The overlays (park pins, raw data) and the look of a pin | [`ParkPinOverlay`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/ParkPinOverlay.kt), [`PinLooks`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/PinLooks.kt) (logos, colours); drawn by [`ParkPinLayer`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/ParkPinLayer.kt) |
| Screen layout, what survives rotation | [`MapScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapScreen.kt) |
| What lies over the map | [`MapOverlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapOverlays.kt); Filters sheet: [`FiltersSheet`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/FiltersSheet.kt); tap and parking cards: [`DashboardCards`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/DashboardCards.kt); [`MapLegend`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapLegend.kt) |
| Control bar and scrubber | [`ControlBar`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/ControlBar.kt), [`Scrubber`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Scrubber.kt) |
| Taps and drags on the map | [`MapGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapGestures.kt); what they select: [`Selections`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Selections.kt) |
| Who moves the camera (fit, *Show on map*, playback, follow, tap shift) | [`MapCamera`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapCamera.kt) decides, [`MapCameraEffect`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapCameraEffect.kt) (`CameraEffect`) runs it on [`MapCameraDriver`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapCameraDriver.kt); the tap shift: `TapShiftEffect` (in `MapCameraEffect`) and `tapShift` in [`CameraPadding`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/CameraPadding.kt); asking from another tab: [`MapRequest`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/MapRequest.kt) |
| The `MapView`, its lifecycle, style, margins | [`MapHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapHost.kt) |
| **Timeline** (`feature/timeline`) |  |
| State, scroll, zoom, day jumps | [`TimelineViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineViewModel.kt) |
| Screen layout, header, cards | [`TimelineScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineScreen.kt), [`TimelineHeader`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHeader.kt), [`TimelineCards`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCards.kt) |
| Drawing, lane widths | [`TimelineDrawing`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineDrawing.kt), [`TimelineLanes`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineLanes.kt); the composable: [`TimelineCanvas`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCanvas.kt) |
| Gestures, what a touch or drag hits | [`TimelineGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineGestures.kt), [`TimelineHits`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHits.kt), [`TimelineEditing`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineEditing.kt) |
| **Account** (`feature/account`) |  |
| Settings screen | [`SettingsScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsScreen.kt), [`SettingsViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsViewModel.kt) |
| Export, open export, restore | [`DataScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/DataScreen.kt), [`DataViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/DataViewModel.kt); banner: [`ImportBanner`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/ImportBanner.kt); a file opened from another app: [`MainActivity`](../../app/src/main/java/com/bagelorb/dudepark/app/MainActivity.kt) |
| About | [`AboutRows`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/AboutRows.kt), [`AboutViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/AboutViewModel.kt) |
| **Shared between tabs** |  |
| Selection, playhead, camera and *Show in Timeline* requests | [`SelectionStore`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/SelectionStore.kt) |
| Own data or an opened export | [`DataSource`](../../app/src/main/java/com/bagelorb/dudepark/core/datasource/DataSource.kt) |
| Activity colours, names, legend; time-range chips | [`ActivityColors`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityColors.kt), [`ActivityLabels`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityLabels.kt), [`ActivityLegend`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityLegend.kt), [`TimeRangeChips`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/TimeRangeChips.kt) |
| **Storage and files** |  |
| Settings: definitions, reading, saving | [`defaults.json`](../../app/src/main/assets/settings/defaults.json), [`SettingKeys`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/SettingKeys.kt), [`SettingsRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/SettingsRepository.kt); [settings](settings.md) |
| Queries on the log and labels | [`LocRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/LocRepository.kt), [`LabelRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/LabelRepository.kt) (parking marks too), [`ParkPinRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ParkPinRepository.kt), [`ActivityEstimateRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ActivityEstimateRepository.kt) |
| Tables, database version, migrations | [`DudeParkDatabase`](../../app/src/main/java/com/bagelorb/dudepark/core/database/DudeParkDatabase.kt); rules: [data](data.md) |
| Export and import format | [`ExportWriter`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportWriter.kt), [`ExportReader`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportReader.kt); [format](export-format.md) |
| Backup and restore | [`BackupRefresher`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRefresher.kt), [`EditBackup`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/EditBackup.kt), [`BackupRestorer`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRestorer.kt) |
| **App** |  |
| Screens and links between features | the tab's graph: [`StatusGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/StatusGraph.kt), [`MapGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/MapGraph.kt), [`TimelineGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/TimelineGraph.kt), [`AccountGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/AccountGraph.kt) |
| Tabs, routes, bottom bar, banner placement | [`AppTabs`](../../app/src/main/java/com/bagelorb/dudepark/app/AppTabs.kt), [`BottomBar`](../../app/src/main/java/com/bagelorb/dudepark/app/BottomBar.kt), [`AppNavigation`](../../app/src/main/java/com/bagelorb/dudepark/app/AppNavigation.kt) |
| App-wide objects; what a ViewModel gets | [`AppContainer`](../../app/src/main/java/com/bagelorb/dudepark/app/AppContainer.kt), [`ViewModels.kt`](../../app/src/main/java/com/bagelorb/dudepark/app/ViewModels.kt) |

## Recipes
- **A new screen:** a route in `Routes` and `tabForRoute` (`AppTabs.kt`), a `composable` in its tab's graph, with a
  ViewModel an extension in `ViewModels.kt`; the way in (for Account: an entry in `AccountMenuScreen`); add the route to
  `AppGraphsTest` and `AppTabsTest`.
- **A new dependency of a ViewModel:** a constructor parameter without a default and its argument in `ViewModels.kt` (a new
  app-wide object is built in `AppContainer`). Tests pass it in `testMapViewModel` or `testTimelineViewModel` (each in its
  package's `TestSources.kt`; a few tests call the constructor) or, for the other ViewModels, in their test class. detekt
  allows 8 constructor parameters, which the Map and Timeline ViewModels already have.
- **A pin logo or colour:** a drawable and an entry in `PinIcon` (or `PinColor`), the option in `defaults.json` for both transports,
  and its two strings. Never remove or rename an option: a stored choice would fall back to the default.
- **A setting:** the steps in [settings](settings.md#adding-a-setting).
- **A database column or table:** [data](data.md#migration-rules): raise the version, add the migration and its test. A new
  table also needs a decision on restore (`BackupRestorer` merges table by table) and on the export
  (`ExportWriter`, `ExportReader`, `ImportStore`).
- **A new kind of edit on a label:** a pure function in `LabelEdits` with its test → `LabelEditor` (transaction, undo) →
  `LabelActions` (interface, `StoredLabelActions`, an `EditKind`; `FakeLabelActions` in tests) → `LabelEditing` →
  `SelectionActions` (when offered) → `SelectionActionSheet` and `sheetCallbacks` → the message in `EditSnackbar`. For a sheet
  button both screens already pass `viewModel.editing`, so neither changes. A drag edit also needs `TimelineEditing`,
  `TimelineGestures`, `CanvasActions` (in `TimelineCanvas`) and its wiring in `TimelineScreen`.
- **Something both tabs show about the track:** a field of `AnalysedTrack` (from the log and detection settings) or of
  `TrackView` (also from labels and marks), tested in `core/track`; then each tab's ViewModel puts it in its state.
- **A new map layer:** plain data in `MapFeatures` or `Overlays` with its test → source and layer in `MapLibreAdapter`
  (`OVERLAY_SOURCES`) → a `LaunchedEffect` in `MapLayerEffects` (data that is not in `MapFeatures`
  also needs a field in `MapUiState`). With a switch: also a `map.show*` setting, a `MapLayer`
  entry, a row in `FiltersSheet` and a line in `MapLibreAdapter.setLayers`.

## Surprises
- Stored names still say *fix*: the export key `fixes`, the table `location_fix`, the setting
  `tracking.fixIntervalSeconds`. They stay.
- The Map and the Timeline read `DataSource` even without an export open. Status, About and *Export…* always use own data.
- A ViewModel must not combine the settings into screen data itself: that pairs new settings with an old track
  ([architecture](architecture.md#the-shared-track)).
- `ActivityEstimateReceiver` is in `app`, not `core.activity`, because it needs the `AppContainer`. Don't rename or move
  it: Play services holds `PendingIntent`s for it, also across updates (`ManifestTest`).
