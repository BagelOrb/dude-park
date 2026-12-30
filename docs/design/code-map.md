# Code map

Where to look first. Open only the row you need; each file starts with KDoc that says what it does. How the parts fit:
[architecture](architecture.md). Paths are under `app/src/main/java/com/bagelorb/dudepark/`, tests mirror them under
`app/src/test/`. The links are checked by `scripts/lint.sh`. Add a row for a new entry point, not for every file.

How the user gets from one screen or dialog to another, and UX questions: [navigation](navigation.md). How to decide on UX: [UX](ux.md).

| To change… | Open |
|------------|------|
| **Recording** |  |
| What is recorded, how often | [`LocationRecorder`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/LocationRecorder.kt) |
| When GPS rests because the user is still | [`StillSkippingSource`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/StillSkippingSource.kt) |
| The foreground service and its notification | [`TrackingService`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingService.kt), [`TrackingNotifications`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingNotifications.kt); what it gets from the application: [`TrackingHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingHost.kt) |
| How a position is obtained | [`FusedLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/FusedLocationSource.kt) (tracking), [`GpsLocationSource`](../../app/src/main/java/com/bagelorb/dudepark/core/location/GpsLocationSource.kt) (GPS check) |
| Activity estimates coming in | [`GoogleActivityUpdates`](../../app/src/main/java/com/bagelorb/dudepark/core/activity/GoogleActivityUpdates.kt) → [`ActivityEstimateReceiver`](../../app/src/main/java/com/bagelorb/dudepark/app/ActivityEstimateReceiver.kt) |
| The estimate of the battery use | [`BatteryUse`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/BatteryUse.kt), [`BatteryViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/BatteryViewModel.kt) |
| Tracking screen, its banner on Home, GPS check | [`TrackingScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingScreen.kt), [`TrackingBanner`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/TrackingBanner.kt), [`GpsCheckScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/tracking/GpsCheckScreen.kt); their `…ViewModel`s |
| **Detection and markers** |  |
| Stops, moves, merging, outliers | [`TrackDetection`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/TrackDetection.kt), from there [`TrackSegmentation`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/TrackSegmentation.kt) and [`StationaryPeriods`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/StationaryPeriods.kt) |
| The activity class of each point and piece, and the activity periods | [`ClassifyActivity`](../../app/src/main/java/com/bagelorb/dudepark/domain/classification/ClassifyActivity.kt), settings by [`ClassificationSettingsOf`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/ClassificationSettingsOf.kt) |
| What detection takes from the settings | [`DetectionSettingsOf`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/DetectionSettingsOf.kt) |
| The class of one Google estimate; the pieces between track points | [`ActivityClasses`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/ActivityClasses.kt), [`DetectedTrack`](../../app/src/main/java/com/bagelorb/dudepark/domain/detection/DetectedTrack.kt) |
| When detection runs, what the Map and the Timeline get | [`TrackAnalysis`](../../app/src/main/java/com/bagelorb/dudepark/core/track/TrackAnalysis.kt); one run: [`AnalysedTrack`](../../app/src/main/java/com/bagelorb/dudepark/core/track/AnalysedTrack.kt) |
| Adding and deleting parking marks and pins, with undo | [`MarkerEditing`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/MarkerEditing.kt) (from a screen), [`MarkerActions`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/MarkerActions.kt) (on the stored data) |
| Merging an activity period into one beside it | [`PeriodEdits`](../../app/src/main/java/com/bagelorb/dudepark/domain/classification/PeriodEdits.kt) (when offered, and its effect), [`PeriodEditButtons`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/ui/PeriodEditButtons.kt), stored by [`ClassCorrectionRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ClassCorrectionRepository.kt) |
| The action sheet and its Undo snackbar | [`SelectionActions`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/SelectionActions.kt) (which buttons), [`SelectionActionSheet`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/ui/SelectionActionSheet.kt), [`EditSnackbar`](../../app/src/main/java/com/bagelorb/dudepark/core/actions/ui/EditSnackbar.kt) |
| When a park pin comes and goes | [`Trips`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/Trips.kt) (where a drive or ride began and ended), [`PinChanges`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/PinChanges.kt); when it looks: [`ParkPinKeeper`](../../app/src/main/java/com/bagelorb/dudepark/core/pins/ParkPinKeeper.kt) |
| **Parkings** |  |
| Which parking is the answer; the other possible ones; the history | [`Parking`](../../app/src/main/java/com/bagelorb/dudepark/domain/parkings/Parking.kt), [`OtherParkings`](../../app/src/main/java/com/bagelorb/dudepark/domain/parkings/OtherParkings.kt); fed by [`ParkingFinder`](../../app/src/main/java/com/bagelorb/dudepark/core/parkings/ParkingFinder.kt) |
| The trip that ended at a parking, or that its vehicle is making since | [`LastTrip`](../../app/src/main/java/com/bagelorb/dudepark/domain/parkings/LastTrip.kt) |
| Correcting a parking, with undo | [`ParkingActions`](../../app/src/main/java/com/bagelorb/dudepark/core/parkings/ParkingActions.kt) |
| Home: state, sheet, layout | [`HomeViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/HomeViewModel.kt), [`HomeSheet`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/HomeSheet.kt), [`HomeScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/HomeScreen.kt), [`ChangeLocation`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/ChangeLocation.kt) |
| Adding a vehicle; asking whether to hide guesses; removing one | [`AddVehicleScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/AddVehicleScreen.kt), [`AddVehicleViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/AddVehicleViewModel.kt); [`HideGuessesDialog`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/HideGuessesDialog.kt); [`RemoveVehicle`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/RemoveVehicle.kt); stored by `VehicleActions` |
| Details of a parking, history, their words | [`ParkingScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/ParkingScreen.kt), [`HistoryScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/HistoryScreen.kt), [`ParkingTexts`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/ParkingTexts.kt) |
| The vehicle of a pin: name, number plate, logo, colour, picture | [`VehicleEditor`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/VehicleEditor.kt), [`VehicleViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/VehicleViewModel.kt); stored by [`VehicleActions`](../../app/src/main/java/com/bagelorb/dudepark/core/vehicles/VehicleActions.kt); choosing or taking a picture: [`PicturePicker`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/PicturePicker.kt), made small by [`PictureReader`](../../app/src/main/java/com/bagelorb/dudepark/core/pictures/PictureReader.kt) |
| The exact place, note and photo of a parking | [`ParkingDetails`](../../app/src/main/java/com/bagelorb/dudepark/core/parkings/ParkingDetails.kt), [`DetailsViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/DetailsViewModel.kt), [`ParkingPhotoRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ParkingPhotoRepository.kt) |
| Which parkings are of the same vehicle | [`VehicleLinks`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/VehicleLinks.kt), by [`PinChain`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/PinChain.kt); stored after each look of the [`ParkPinKeeper`](../../app/src/main/java/com/bagelorb/dudepark/core/pins/ParkPinKeeper.kt) |
| Saying where a vehicle stands | [`PlaceVehicle`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/PlaceVehicle.kt) (which pins change), stored by `VehicleActions.place` |
| Saying a pin is of another vehicle | [`VehicleSwap`](../../app/src/main/java/com/bagelorb/dudepark/domain/pins/VehicleSwap.kt) (which pins change), [`VehicleActions`](../../app/src/main/java/com/bagelorb/dudepark/core/vehicles/VehicleActions.kt) (stored, undo), [`VehicleSwap`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/VehicleSwap.kt) (the list) |
| The ring that sets how accurate a place is | [`AccuracyRing`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/AccuracyRing.kt); the shaded circles: [`AccuracyCircles`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/AccuracyCircles.kt) |
| The markers and camera of these maps | [`PinMarkers`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/PinMarkers.kt), [`ParkingMap`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/ParkingMap.kt); drawn by [`ParkingLayer`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/ParkingLayer.kt) |
| The my-location button, also on the raw data map | [`MyLocationButton`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/MyLocationButton.kt), [`MyLocationViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/MyLocationViewModel.kt) |
| Pointing out where a vehicle is, in *Add vehicle* and *Change location*: pin, camera, detected places | [`LocationChooser`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/LocationChooser.kt) |
| Searching an address or place in that | [`PlaceSearchField`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/PlaceSearchField.kt), [`PlaceSearchViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/parkings/PlaceSearchViewModel.kt); looked up by [`GeocoderPlaceFinder`](../../app/src/main/java/com/bagelorb/dudepark/core/location/GeocoderPlaceFinder.kt) |
| **Raw data: Map** (`feature/map`) |  |
| State, filters, playback, previous/next | [`MapViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapViewModel.kt) |
| What is drawn, as plain data | [`MapFeatures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapFeatures.kt), [`Overlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Overlays.kt) |
| How it is drawn (layers, colours) | [`MapLibreAdapter`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLibreAdapter.kt), fed by [`MapLayerEffects`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLayerEffects.kt) |
| The overlays (park pins, raw data) and the look of a pin | [`ParkPinOverlay`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/ParkPinOverlay.kt), [`PinLooks`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/PinLooks.kt) (logos, colours, the vehicle's own), in lists [`PinBadge`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/PinBadge.kt); drawn by [`ParkPinLayer`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/ParkPinLayer.kt) |
| Screen layout, what survives rotation | [`MapScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapScreen.kt) |
| What lies over the map | [`MapOverlays`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapOverlays.kt); Filters sheet: [`FiltersSheet`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/FiltersSheet.kt); tap and parking cards: [`DashboardCards`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/DashboardCards.kt); [`MapLegend`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapLegend.kt) |
| Control bar and scrubber | [`ControlBar`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/ControlBar.kt), [`Scrubber`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Scrubber.kt) |
| Taps and drags on the map | [`MapGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapGestures.kt); what they select: [`Selections`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Selections.kt) |
| Who moves the camera (fit, *Show on map*, playback, follow, tap shift) | [`MapCamera`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapCamera.kt) decides, [`MapCameraEffect`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/MapCameraEffect.kt) (`CameraEffect`) runs it on [`MapCameraDriver`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapCameraDriver.kt); the tap shift: `TapShiftEffect` (in `MapCameraEffect`) and `tapShift` in [`CameraPadding`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/CameraPadding.kt); asking from another tab: [`MapRequest`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/MapRequest.kt) |
| The streets under a map, and what it shows without them | [`Basemap`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/Basemap.kt) (when), [`MapLibreBasemap`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapLibreBasemap.kt) (how) |
| The `MapView`, its lifecycle, margins | [`MapHost`](../../app/src/main/java/com/bagelorb/dudepark/feature/map/maplibre/MapHost.kt) |
| **Raw data: Timeline** (`feature/timeline`) |  |
| State, scroll, zoom, day jumps | [`TimelineViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineViewModel.kt) |
| Screen layout, header, cards | [`TimelineScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineScreen.kt), [`TimelineHeader`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHeader.kt), [`TimelineCards`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCards.kt) |
| Drawing, the text in an event | [`TimelineDrawing`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineDrawing.kt), [`EventText`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/EventText.kt); the composable: [`TimelineCanvas`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineCanvas.kt) |
| Gestures, what a touch or drag hits | [`TimelineGestures`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineGestures.kt), [`TimelineHits`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineHits.kt), [`TimelineDrag`](../../app/src/main/java/com/bagelorb/dudepark/feature/timeline/TimelineDrag.kt) |
| **Settings** (`feature/account`) |  |
| Settings menu, the page of a setting, a page | [`SettingsMenuScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsMenuScreen.kt), [`SettingsPage`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsPage.kt), [`SettingsScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsScreen.kt), [`SettingsViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/SettingsViewModel.kt) |
| Export, open export, restore | [`DataScreen`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/DataScreen.kt), [`DataViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/DataViewModel.kt); banner: [`ImportBanner`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/ImportBanner.kt); a file opened from another app: [`MainActivity`](../../app/src/main/java/com/bagelorb/dudepark/app/MainActivity.kt) |
| About | [`AboutRows`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/AboutRows.kt), [`AboutViewModel`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/AboutViewModel.kt) |
| Why the app stopped: errors, Android's list of exits | recorded by [`CrashRecorder`](../../app/src/main/java/com/bagelorb/dudepark/core/exits/CrashRecorder.kt) in the [`CrashLog`](../../app/src/main/java/com/bagelorb/dudepark/core/exits/CrashLog.kt), read by [`AndroidExitHistory`](../../app/src/main/java/com/bagelorb/dudepark/core/exits/AndroidExitHistory.kt), shown by [`PastExitsSection`](../../app/src/main/java/com/bagelorb/dudepark/feature/account/PastExitsSection.kt) |
| **Shared by the raw data's views** |  |
| Selection, playhead, camera and *Show in Timeline* requests | [`SelectionStore`](../../app/src/main/java/com/bagelorb/dudepark/core/selection/SelectionStore.kt) |
| Own data or an opened export | [`DataSource`](../../app/src/main/java/com/bagelorb/dudepark/core/datasource/DataSource.kt) |
| Activity colours, names, legend; time-range chips | [`ActivityColors`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityColors.kt), [`ActivityLabels`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityLabels.kt), [`ActivityLegend`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/ActivityLegend.kt), [`TimeRangeChips`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/TimeRangeChips.kt) |
| **Storage and files** |  |
| Settings: definitions, reading, saving | [`defaults.json`](../../app/src/main/assets/settings/defaults.json), [`SettingKeys`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/SettingKeys.kt), [`SettingsRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/settings/SettingsRepository.kt); [settings](settings.md) |
| Queries on the log and parking marks | [`LocRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/LocRepository.kt), [`ParkingMarkRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ParkingMarkRepository.kt), [`ParkPinRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ParkPinRepository.kt), [`VehicleRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/VehicleRepository.kt), [`ActivityEstimateRepository`](../../app/src/main/java/com/bagelorb/dudepark/core/data/ActivityEstimateRepository.kt) |
| Tables, database version, migrations | [`DudeParkDatabase`](../../app/src/main/java/com/bagelorb/dudepark/core/database/DudeParkDatabase.kt); rules: [data](data.md) |
| Export and import format | [`ExportWriter`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportWriter.kt), [`ExportReader`](../../app/src/main/java/com/bagelorb/dudepark/core/export/ExportReader.kt); [format](export-format.md) |
| Backup and restore | [`BackupRefresher`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRefresher.kt), [`EditBackup`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/EditBackup.kt), [`BackupRestorer`](../../app/src/main/java/com/bagelorb/dudepark/core/backup/BackupRestorer.kt) |
| **App** |  |
| Screens and links between features | [`HomeGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/HomeGraph.kt), [`SettingsGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/SettingsGraph.kt), [`RawDataGraph`](../../app/src/main/java/com/bagelorb/dudepark/app/RawDataGraph.kt) |
| Routes; what opens when an export does; the frame of a screen | [`Routes`](../../app/src/main/java/com/bagelorb/dudepark/app/Routes.kt), [`AppNavigation`](../../app/src/main/java/com/bagelorb/dudepark/app/AppNavigation.kt), [`SubScreen`](../../app/src/main/java/com/bagelorb/dudepark/core/ui/SubScreen.kt) |
| App-wide objects; what a ViewModel gets | [`AppContainer`](../../app/src/main/java/com/bagelorb/dudepark/app/AppContainer.kt), [`ViewModels.kt`](../../app/src/main/java/com/bagelorb/dudepark/app/ViewModels.kt) |

## Recipes
- **A new screen:** a route in `Routes`, a `composable` in a `SubScreen` in one of the graphs, with a
  ViewModel an extension in `ViewModels.kt`; the way in (for settings: an entry in `SettingsMenuScreen`, or in `DeveloperEntries` when it
  is for debugging); add the route to `RoutesTest`.
- **A new dependency of a ViewModel:** a constructor parameter without a default and its argument in `ViewModels.kt` (a new
  app-wide object is built in `AppContainer`). Tests pass it in `testMapViewModel` or `testTimelineViewModel` (each in its
  package's `TestSources.kt`; a few tests call the constructor) or, for the other ViewModels, in their test class. detekt
  allows 8 constructor parameters, which the Map and Timeline ViewModels already have.
- **A pin logo or colour:** a drawable and an entry in `PinIcon` (or `PinColor`), the option in `defaults.json` for both transports,
  and its two strings. Never remove or rename an option: a stored choice would fall back to the default.
- **A setting:** the steps in [settings](settings.md#adding-a-setting).
- **A new optional fact about a loc:** no database change: a field of `LocExtra`, its key in `LocExtraCodec`, `ExportWriter` and
  `ExportReader` ([data](data.md#the-extra-column-of-the-location-log)).
- **A database column or table:** [data](data.md#migration-rules): raise the version, add the migration and its test. A new
  table also needs a decision on restore (`BackupRestorer` merges table by table) and on the export
  (`ExportWriter`, `ExportReader`, `ImportStore`).
- **A new kind of edit from the sheet or a card:** `MarkerActions` (interface, `StoredMarkerActions`, an `EditKind`;
  `FakeMarkerActions` in tests) → `MarkerEditing` → `SelectionActions` (when offered) → `SelectionActionSheet` and
  `sheetCallbacks` → the message in `EditSnackbar`. For a sheet button both screens already pass `viewModel.editing`, so neither
  changes.
- **Something the Map and the Timeline both show about the track:** a field of `AnalysedTrack` (from the log and detection settings) or of
  `TrackView` (also from the parking marks), tested in `core/track`; then each one's ViewModel puts it in its state.
- **A new map layer:** plain data in `MapFeatures` or `Overlays` with its test → source and layer in `MapLibreAdapter`
  (`OVERLAY_SOURCES`) → a `LaunchedEffect` in `MapLayerEffects` (data that is not in `MapFeatures`
  also needs a field in `MapUiState`). With a switch: also a `map.show*` setting, a `MapLayer`
  entry, a row in `FiltersSheet` and a line in `MapLibreAdapter.setLayers`.

## Surprises
- Stored names still say *fix*: the export key `fixes`, the table `location_fix`, the setting
  `tracking.fixIntervalSeconds`. They stay.
- The Map and the Timeline read `DataSource` even without an export open. The parkings, Tracking, About and *Export…* always use own data.
- A ViewModel must not combine the settings into screen data itself: that pairs new settings with an old track
  ([architecture](architecture.md#the-shared-track)).
- `ActivityEstimateReceiver` is in `app`, not `core.activity`, because it needs the `AppContainer`. Don't rename or move
  it: Play services holds `PendingIntent`s for it, also across updates (`ManifestTest`).
