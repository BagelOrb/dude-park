package com.bagelorb.dudepark.app

import com.bagelorb.dudepark.core.model.SystemZoneClock
import com.bagelorb.dudepark.feature.account.AboutViewModel
import com.bagelorb.dudepark.feature.account.DataViewModel
import com.bagelorb.dudepark.feature.account.ImportBannerViewModel
import com.bagelorb.dudepark.feature.account.SettingsViewModel
import com.bagelorb.dudepark.feature.map.MapSources
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.timeline.TimelineViewModel
import com.bagelorb.dudepark.feature.tracking.GpsCheckViewModel
import com.bagelorb.dudepark.feature.tracking.TrackingViewModel
import java.time.Clock
import kotlinx.coroutines.Dispatchers

/*
 * How each ViewModel is built from the [AppContainer]: the one place that names what a screen gets. The Map and the Timeline read
 * the `DataSource` view (own data or an opened export) and count days in the device's time zone.
 */

fun AppContainer.importBannerViewModel() = ImportBannerViewModel(dataSource)

fun AppContainer.trackingViewModel() =
    TrackingViewModel(locRepository, activityEstimateRepository, trackingState, trackingController, locationPrerequisites)

fun AppContainer.gpsCheckViewModel() = GpsCheckViewModel(locationSource, clock, settingsRepository)

fun AppContainer.mapViewModel() = MapViewModel(
    dataSource.locs,
    dataSource.estimates,
    dataSource.settings,
    Clock.systemDefaultZone(),
    MapSources(
        labels = dataSource.labels,
        parkingMarks = dataSource.parkingMarks,
        selections = selectionStore,
        readOnly = dataSource.readOnly,
        isTracking = trackingState.isTracking,
        actions = labelActions,
        compute = Dispatchers.Default,
    ),
)

fun AppContainer.timelineViewModel() = TimelineViewModel(
    trackAnalysis,
    dataSource.settings,
    locationPrerequisites,
    SystemZoneClock,
    selectionStore,
    labelActions,
    dataSource.readOnly,
    compute = Dispatchers.Default,
)

fun AppContainer.settingsViewModel() = SettingsViewModel(settingsRepository)

fun AppContainer.dataViewModel() = DataViewModel(databaseRestore, backupAvailable, dataSource, dataExporter, settingsRepository)

fun AppContainer.aboutViewModel() = AboutViewModel(
    locRepository,
    activityEstimateRepository,
    labelRepository,
    parkingMarkRepository,
    locationPrerequisites,
    appVersion,
    settingsRepository,
    backupState,
    deviceEnvironment,
    importedFileName,
)
