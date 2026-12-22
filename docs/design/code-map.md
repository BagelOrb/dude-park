# Code map

Where to look first. Open only the row you need; each file starts with KDoc
that says what it does. The links are checked by `scripts/lint.sh`, so a
renamed file fails the check until its row is updated. Add a row when a change
adds a new entry point, not for every file.

| To change… | Open |
|------------|------|
| **Tracking and data coming in** |  |
| What is recorded, how often | [`LocationRecorder`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/LocationRecorder.kt); the service around it: [`TrackingService`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingService.kt), which gets its objects from the application through [`TrackingHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingHost.kt) |
| How a position is obtained | [`FusedLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/FusedLocationSource.kt), [`GpsLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/GpsLocationSource.kt) |
| Activity estimates coming in | [`GoogleActivityUpdates`](../../app/src/main/java/com/bagelorb/dudepark/core/activity/GoogleActivityUpdates.kt) → [`ActivityEstimateReceiver`](../../app/src/main/java/com/bagelorb/dudepark/app/ActivityEstimateReceiver.kt) |
| **Detection and labels** |  |
| Stops, moves, merging, outliers | [`TrackDetection`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/TrackDetection.kt) (`detectTrack` with merging on, `undetectedTrack` with it off; [`AnalysedTrack`](../../app/src/main/java/com/bagelorb/dudepark/core/track/AnalysedTrack.kt) picks by `map.mergeStationary`) |
| The route from the log to the tabs (when detection runs, what gets cancelled) | [`TrackAnalysis`](../../app/src/main/java/com/bagelorb/dudepark/core/track/TrackAnalysis.kt); one run: [`AnalysedTrack`](../../app/src/main/java/com/bagelorb/dudepark/core/track/AnalysedTrack.kt) |
| What detection takes from the settings | [`DetectionSettingsOf`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/DetectionSettingsOf.kt) |
| The activity class of a stop or a line piece | [`ActivityClasses`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/ActivityClasses.kt) (the class rules), [`DetectedTrack`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/DetectedTrack.kt) (stops, pieces, spans) |
| What a label edit does (assign, split, merge) | [`LabelEdits`](../../app/src/main/java/com/bagelorb/dudepark/domain/labels/LabelEdits.kt); transaction and undo: [`LabelEditor`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelEditor.kt) |
| Running an edit from a screen (outcome, reselection) | [`LabelEditing`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelEditing.kt); on the stored data: [`LabelActions`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/LabelActions.kt) |
| Which edit buttons are offered | [`SelectionActions`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/SelectionActions.kt); the sheet: [`SelectionActionSheet`](../../app/src/main/java/com/bagelorb/dudepark/core/labels/ui/SelectionActionSheet.kt) |
| Agreement between labels and detection | [`Agreement`](../../app/src/main/java/com/bagelorb/dudepark/domain/labels/Agreement.kt); the card: [`AgreementCardValues`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/AgreementCardValues.kt) |
| **Map** |  |
| Map state, filters, playback | [`MapViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapViewModel.kt) |
| What is drawn, as plain data | [`MapFeatures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapFeatures.kt), [`Overlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Overlays.kt) |
| How it is drawn (layers, colours) | [`MapLibreAdapter`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLibreAdapter.kt) |
| Screen wiring and layout | [`MapScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapScreen.kt); over the map: [`MapOverlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapOverlays.kt) |
| Taps and gestures on the map | [`MapGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapGestures.kt); what a tap hits: [`Selections`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Selections.kt) |
| Who moves the camera (fit, *Show on map*, playback, follow) | [`MapCamera`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapCamera.kt); the moves themselves: [`MapCameraDriver`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapCameraDriver.kt); asking from another tab: [`MapRequest`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/MapRequest.kt) |
| The `MapView`, its lifecycle, style, margins | [`MapHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapHost.kt) |
| **Timeline** |  |
| Timeline state, scroll, zoom | [`TimelineViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineViewModel.kt) |
| Screen wiring and layout | [`TimelineScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineScreen.kt); above the lanes: [`TimelineHeader`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHeader.kt); cards over them: [`TimelineCards`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCards.kt) |
| Drawing | [`TimelineCanvas`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCanvas.kt) (state), [`TimelineDrawing`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineDrawing.kt); lane widths: [`TimelineLanes`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineLanes.kt) |
| Gestures | [`TimelineGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineGestures.kt) |
| What a touch or drag hits | [`TimelineHits`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHits.kt), [`TimelineEditing`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineEditing.kt) |
| **Shared between tabs** |  |
| Selection and playhead | [`SelectionStore`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/SelectionStore.kt) |
| Own data or an opened export | [`DataSource`](../../app/src/main/java/com/bagelorb/dudepark/core/datasource/DataSource.kt): the Map and the Timeline read through it; Status and About always show own data |
| Colours and names of activities | [`ActivityColors`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityColors.kt), [`ActivityLabels`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityLabels.kt) |
| **Storage and files** |  |
| Queries on the log and labels | [`LocRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/LocRepository.kt), [`LabelRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/LabelRepository.kt) |
| Tables, database version, migrations | [`DudeParkDatabase`](../../app/src/main/java/com/bagelorb/dudepark/core/database/DudeParkDatabase.kt); rules: [data](data.md) |
| Export and import format | [`ExportWriter`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportWriter.kt), [`ExportReader`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportReader.kt); format: [export-format](export-format.md) |
| Backup and restore | [`BackupRefresher`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRefresher.kt), [`BackupRestorer`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRestorer.kt) |
| **App** |  |
| A new screen or a link between features | its tab's graph: [`StatusGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/StatusGraph.kt), [`MapGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/MapGraph.kt), [`TimelineGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/TimelineGraph.kt), [`AccountGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/AccountGraph.kt); routes and their tab: [`AppTabs`](../../app/src/main/java/com/bagelorb/dudepark/app/AppTabs.kt) |
| A new tab, the bottom bar, the import banner | [`AppTabs`](../../app/src/main/java/com/bagelorb/dudepark/app/AppTabs.kt), [`BottomBar`](../../app/src/main/java/com/bagelorb/dudepark/app/BottomBar.kt), [`AppNavigation`](../../app/src/main/java/com/bagelorb/dudepark/app/AppNavigation.kt) |
| Creating app-wide objects | [`AppContainer`](../../app/src/main/java/com/bagelorb/dudepark/app/AppContainer.kt) |
| What a ViewModel gets | [`ViewModels.kt`](../../app/src/main/java/com/bagelorb/dudepark/app/ViewModels.kt) |

## Recipes
- **A new dependency of a ViewModel:** a constructor parameter without a default, plus one line in `ViewModels.kt`; tests
  pass it through their builder (`testMapViewModel`, `testTimelineViewModel`, the builders in `core/testing`).
- **A setting:** the four steps in [settings](settings.md#adding-a-setting).
- **A database column or table:** [data](data.md): raise the version, add the migration and its test.
- **A new kind of edit on a label:** a pure function in `LabelEdits` with its test → `LabelEditor` (transaction, undo) →
  `LabelActions` (outcome for the snackbar) → `LabelEditing` (what both tabs call) → `SelectionActions` (when it is offered) → the sheet and its
  `sheetCallbacks`. Both screens pass `viewModel.editing` to it, so neither changes.
- **Something both tabs show about the track:** a field of `AnalysedTrack` (from the log and the detection settings) or of
  `TrackView` (also from labels and marks), with its test in `core/track`.
- **A new map layer:** plain data in `MapFeatures` or `Overlays` with its test → `MapLibreAdapter` → a `LaunchedEffect` in `MapLayerEffects`;
  with a switch, also a `map.show*` setting and a `MapLayer` entry
  (`MapLayers` is the set of those shown).

## Surprises
Things that aren't where their name suggests:
- The export file lists the locs under the key `fixes`, and the table of the log is `location_fix`: stored names, which stay.
- `DataSource` (`core.datasource`) is what the Map and the Timeline read from, also without an export open.
- `TrackAnalysis` is one object for both tabs, so the start of *Today* and *Last 24 hours* is taken again only when the range
  changes or after both tabs have been away. A ViewModel doesn't combine the settings into screen data itself: that pairs new
  settings with an old track.
- `ActivityEstimateReceiver` is in `app`, not `core.activity`, because it needs the `AppContainer`. Don't rename or move it: Play services holds `PendingIntent`s for it, also across updates (`ManifestTest`).
