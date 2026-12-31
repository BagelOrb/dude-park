package com.bagelorb.dudepark.app

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.bagelorb.dudepark.core.model.SystemZoneClock
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.BatteryViewModel
import com.bagelorb.dudepark.feature.account.DamageViewModel
import com.bagelorb.dudepark.feature.account.DataViewModel
import com.bagelorb.dudepark.feature.account.ImportBannerViewModel
import com.bagelorb.dudepark.feature.account.SettingsPage
import com.bagelorb.dudepark.feature.account.SettingsViewModel
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.map.parkings.AddVehicleViewModel
import com.bagelorb.dudepark.feature.map.parkings.DetailsViewModel
import com.bagelorb.dudepark.feature.map.parkings.HistoryViewModel
import com.bagelorb.dudepark.feature.map.parkings.HomeViewModel
import com.bagelorb.dudepark.feature.map.parkings.MyLocationViewModel
import com.bagelorb.dudepark.feature.map.parkings.ParkingViewModel
import com.bagelorb.dudepark.feature.map.parkings.PlaceSearchViewModel
import com.bagelorb.dudepark.feature.map.parkings.VehicleViewModel
import com.bagelorb.dudepark.feature.timeline.TimelineViewModel
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel
import kotlinx.coroutines.Dispatchers

/*
 * How each ViewModel is built from the [AppContainer]: the one place that names what a screen gets. The raw data's map and timeline read
 * the `DataSource` view (own data or an opened export) and count days in the device's time zone.
 */

fun AppContainer.importBannerViewModel() = ImportBannerViewModel(dataSource)

fun AppContainer.homeViewModel(saved: SavedStateHandle) =
    HomeViewModel(parkingFinder, parkingActions, vehicleActions, locRepository.observeLatest(), settingsRepository, clock, saved)

fun AppContainer.myLocationViewModel() = MyLocationViewModel(locationSource, locRepository.observeLatest(), settingsRepository)

fun AppContainer.placeSearchViewModel() = PlaceSearchViewModel(placeFinder, settingsRepository)

fun AppContainer.addVehicleViewModel() = AddVehicleViewModel(
    parkingFinder, parkingActions, vehicleActions, locationSource, locRepository.observeLatest(), settingsRepository, clock,
)

fun AppContainer.parkingViewModel(source: ParkingSource) =
    ParkingViewModel(source, parkingFinder, vehicleActions, locRepository.observeLatest(), settingsRepository)

fun AppContainer.detailsViewModel(source: ParkingSource) = DetailsViewModel(source, parkingDetails, pictureReader, settingsRepository)

fun AppContainer.vehicleViewModel(pinId: Long) =
    VehicleViewModel(pinId, parkingFinder, vehicleActions, pictureReader, settingsRepository)

/** Of the trips up to now, those of the vehicle with [vehicleId] first, if it is not null. */
fun AppContainer.historyViewModel(vehicleId: Long?) = HistoryViewModel(tripHistory(), vehicleActions, settingsRepository, vehicleId)

fun AppContainer.trackingViewModel() =
    TrackingViewModel(locRepository, activityEstimateRepository, trackingState, trackingController, locationPrerequisites)

fun AppContainer.gpsCheckViewModel() = GpsCheckViewModel(locationSource, clock, settingsRepository)

fun AppContainer.mapViewModel() = MapViewModel(
    trackAnalysis,
    dataSource.settings,
    selectionStore,
    markerActions,
    dataSource.readOnly,
    trackingState.isTracking,
    SystemZoneClock,
    compute = Dispatchers.Default,
)

fun AppContainer.timelineViewModel() = TimelineViewModel(
    trackAnalysis,
    dataSource.settings,
    locationPrerequisites,
    SystemZoneClock,
    selectionStore,
    markerActions,
    dataSource.readOnly,
    compute = Dispatchers.Default,
)

/** One [page] of the settings, or all of them. */
fun AppContainer.settingsViewModel(page: SettingsPage?) = SettingsViewModel(settingsRepository, page)

fun AppContainer.damageViewModel() = DamageViewModel(backupState, databaseRestore)

fun AppContainer.dataViewModel() =
    DataViewModel(databaseRestore, backupAvailable, dataSource, dataExporter, settingsRepository) { message, error ->
        Log.w("Export", message, error)
    }

fun AppContainer.aboutViewModel() = AboutViewModel(
    locRepository,
    activityEstimateRepository,
    parkingMarkRepository,
    locationPrerequisites,
    appVersion,
    settingsRepository,
    backupState,
    deviceEnvironment,
    exitHistory,
    importedFileName,
)

fun AppContainer.batteryViewModel() =
    BatteryViewModel(locRepository, activityEstimateRepository, deviceEnvironment, settingsRepository, clock)
