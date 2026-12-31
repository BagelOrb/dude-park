package com.bagelorb.dudepark.app

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import androidx.room.Room
import com.bagelorb.dudepark.BuildConfig
import com.bagelorb.dudepark.core.actions.StoredMarkerActions
import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.activity.GoogleActivityUpdates
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.backup.BackupRestorer
import com.bagelorb.dudepark.core.backup.BackupTarget
import com.bagelorb.dudepark.core.backup.ChangeBackup
import com.bagelorb.dudepark.core.backup.ContentResolverBackupFileOpener
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.DatabaseSnapshot
import com.bagelorb.dudepark.core.backup.MediaStoreBackupEntries
import com.bagelorb.dudepark.core.backup.MediaStoreBackupTarget
import com.bagelorb.dudepark.core.backup.NoBackupTarget
import com.bagelorb.dudepark.core.backup.RestoredLogPins
import com.bagelorb.dudepark.core.backup.RestoredRowsStore
import com.bagelorb.dudepark.core.backup.SharedPreferencesBackupState
import com.bagelorb.dudepark.core.backup.SnapshotBackup
import com.bagelorb.dudepark.core.backup.backupKeepingOf
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.ParkingPhotoRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomClassCorrectionRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkPinRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.data.RoomParkingPhotoRepository
import com.bagelorb.dudepark.core.data.RoomVehicleRepository
import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.RoomSettingsMirror
import com.bagelorb.dudepark.core.database.SetAsideOpenHelperFactory
import com.bagelorb.dudepark.core.database.changesBesideLog
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.datasource.ViewedParkPins
import com.bagelorb.dudepark.core.environment.AndroidDeviceEnvironment
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.environment.downloadText
import com.bagelorb.dudepark.core.environment.hasNetwork
import com.bagelorb.dudepark.core.environment.networkChanges
import com.bagelorb.dudepark.core.exits.AndroidExitHistory
import com.bagelorb.dudepark.core.exits.CrashLog
import com.bagelorb.dudepark.core.exits.ExitHistory
import com.bagelorb.dudepark.core.export.DataExporter
import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.RoomImportStore
import com.bagelorb.dudepark.core.export.displayNameOf
import com.bagelorb.dudepark.core.location.AndroidLocationPrerequisites
import com.bagelorb.dudepark.core.location.FusedLocationSource
import com.bagelorb.dudepark.core.location.GeocoderPlaceFinder
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.location.PlaceFinder
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.model.SystemZoneClock
import com.bagelorb.dudepark.core.parkings.ParkingActions
import com.bagelorb.dudepark.core.parkings.ParkingAnnouncer
import com.bagelorb.dudepark.core.parkings.ParkingDetails
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.parkings.ParkingNotification
import com.bagelorb.dudepark.core.parkings.StoredParkingActions
import com.bagelorb.dudepark.core.parkings.TripHistory
import com.bagelorb.dudepark.core.pictures.ContentPictureReader
import com.bagelorb.dudepark.core.pictures.PictureReader
import com.bagelorb.dudepark.core.pictures.fileAuthorityOf
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.ContentResolverSettingsDocuments
import com.bagelorb.dudepark.core.settings.FileSettingsStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.track.TrackAnalysis
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.feature.map.BasemapServer
import com.bagelorb.dudepark.feature.map.maplibre.MapLibreAdapter
import com.bagelorb.dudepark.feature.map.parkings.OpenParking
import com.bagelorb.dudepark.feature.map.parkings.SystemParkingNotification
import com.bagelorb.dudepark.feature.tracking.AdaptiveSource
import com.bagelorb.dudepark.feature.tracking.BlindWatch
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.ServiceTrackingController
import com.bagelorb.dudepark.feature.tracking.StillSkippingSource
import com.bagelorb.dudepark.feature.tracking.TrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingResumer
import com.bagelorb.dudepark.feature.tracking.TrackingState
import com.bagelorb.dudepark.feature.tracking.TrackingSwitch
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URL
import java.time.Clock
import java.time.Duration
import java.time.ZoneId
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Manual dependency injection: builds and holds the app's long-lived objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val appVersion = AppVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, DudeParkDatabase.VERSION, BuildConfig.GIT_SHA)

    val clock: Clock = Clock.systemUTC()

    private val settingsSpec =
        SettingsSpec.parse(appContext.assets.open("settings/defaults.json").use { it.readBytes().toString(Charsets.UTF_8) })
    private val documents = ContentResolverSettingsDocuments(appContext.contentResolver)
    private val fusedLocationSource = FusedLocationSource(appContext)
    val locationSource: LocationSource = fusedLocationSource
    val placeFinder: PlaceFinder = GeocoderPlaceFinder(appContext)

    val backupState = SharedPreferencesBackupState.of(appContext)
    private val restoredRows = RestoredRowsStore(File(appContext.filesDir, "restored-rows.txt")) { message, error ->
        Log.w("Backup", message, error)
    }

    /** Whether earlier damage wasn't dealt with yet at the last one. No restart then, or a broken storage would cause them for ever. */
    @Volatile
    private var isDamagedOnTop = false

    /** Set before the damaged database closes, so before anything fails for that. */
    @Volatile
    private var isRestarting = false
    private val database = Room.databaseBuilder(appContext, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME)
        .openHelperFactory(
            SetAsideOpenHelperFactory(
                onDamaged = {
                    isDamagedOnTop = backupState.onDamaged()
                    restoredRows.forget()
                },
                onClosing = { isRestarting = !isDamagedOnTop },
                onUnusable = { if (isRestarting) restartApp(appContext) },
            ) { message -> Log.e("Database", message) },
        )
        .build()
    val locRepository: LocRepository = RoomLocRepository(database.locDao())

    /**
     * The one settings repository: defaults from `assets/settings/defaults.json`, the user's changes in `filesDir/settings.json`, and a
     * copy of that file in the database (`settings_snapshot`) so a backup carries it. Only the live database gets the copy, never
     * `imported.db`.
     */
    val settingsRepository = SettingsRepository(
        settingsSpec, FileSettingsStore(File(appContext.filesDir, "settings.json")), documents,
        RoomSettingsMirror(database.settingsSnapshotDao(), clock, CoroutineScope(SupervisorJob() + Dispatchers.IO)) { message ->
            Log.w("Settings", message)
        },
    ) { message -> Log.w("Settings", message) }.also { it.syncMirror() } // a user who never opens Settings still gets them in the backup

    val activityEstimateRepository: ActivityEstimateRepository = RoomActivityEstimateRepository(database.activityEstimateDao())

    val parkingMarkRepository: ParkingMarkRepository = RoomParkingMarkRepository(database.parkingMarkDao(), clock)
    private val classCorrectionRepository: ClassCorrectionRepository = RoomClassCorrectionRepository(database.classCorrectionDao(), clock)
    private val activityUpdates: ActivityUpdates =
        GoogleActivityUpdates(appContext, ActivityEstimateReceiver::class.java) { locationPrerequisites.activityRecognitionGranted() }

    // Backup copy in Documents/DudePark/, and restoring from it by merging. Android 11+ only: the snapshot uses
    // `VACUUM INTO`, which needs SQLite 3.27, and Android 10 (API 29) ships 3.22.
    val backupAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    private val backupTarget: BackupTarget = if (backupAvailable) {
        val entries = MediaStoreBackupEntries(appContext.contentResolver) { message, error -> Log.w("Backup", message, error) }
        MediaStoreBackupTarget(entries, backupState, ZoneId::systemDefault) { backupKeepingOf(settingsRepository.settings.value) }
    } else {
        NoBackupTarget
    }
    private val backup = SnapshotBackup(DatabaseSnapshot(database, File(appContext.cacheDir, "backup/snapshot.db"), clock), backupTarget) {
        settingsRepository.flushMirror()
    }
    private val backupRefresher =
        BackupRefresher(backup, clock, settingsRepository, backupState.takeIf { backupAvailable }) { message, error ->
            Log.w("Backup", message, error)
        }
    private val changeBackup = ChangeBackup(
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        wait = { Duration.ofSeconds(settingsRepository.settings.value[SettingKeys.BACKUP_AFTER_EDIT_SECONDS].toLong()) },
        retryAfter = { Duration.ofMinutes(settingsRepository.settings.value[SettingKeys.BACKUP_RETRY_MINUTES].toLong()) },
        backUp = backupRefresher::backUpChanges,
    ).also { if (backupAvailable) backUpWhatChanges(it) }

    /** Also what changed just before the process ended the last time, as the first one comes at once. */
    private fun backUpWhatChanges(changeBackup: ChangeBackup) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            database.changesBesideLog()
                .catch { Log.w("Backup", "Following the changes ended", it) } // damage closed the database
                .collect { changeBackup.onChanged() }
        }
    }

    val databaseRestore: DatabaseRestore = BackupRestorer(
        appContext, database, ContentResolverBackupFileOpener(appContext.contentResolver), restoredRows,
        File(appContext.cacheDir, "restore"), clock,
        log = { message, error -> Log.w("Backup", message, error) },
        onRestored = { uri, result ->
            backupState.onRestored(uri)
            parkPinKeeper.startOver() // a restored pin may be one that a trip in my log has left from
            // Or new damage would offer a full copy from before the restore, which may hold next to nothing. One without the restored log
            // would only stand between the user and the full copy that is still to be restored.
            if (result.holdsLog) CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { backupRefresher.backUpNow() }
        },
    )

    private val vehicleRepository: VehicleRepository = RoomVehicleRepository(database.vehicleDao())
    private val parkingPhotoRepository: ParkingPhotoRepository = RoomParkingPhotoRepository(database.spotPhotoDao()).also { photos ->
        // A deletion of a mark leaves its photo until here.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { photos.deleteOfDeletedMarks() }
    }
    val parkPinRepository: ParkPinRepository =
        RoomParkPinRepository(database.parkPinDao(), database.pinDetailsDao(), vehicleRepository, parkingPhotoRepository, clock)
    private val ownData = OwnData(
        locRepository, activityEstimateRepository, parkingMarkRepository, settingsRepository, classCorrectionRepository,
    )

    /** The parkings, always those in my own data. */
    val parkingFinder = ParkingFinder(ownData, parkPinRepository, vehicleRepository, clock, Dispatchers.Default)

    /** The trips up to now, always those in my own data; made anew each time the history is opened. */
    fun tripHistory() = TripHistory(ownData, parkPinRepository, clock, Dispatchers.Default)

    private val parkingNotification: ParkingNotification = SystemParkingNotification(appContext)
    private val parkingAnnouncer = ParkingAnnouncer(
        parkingFinder, parkPinRepository, locRepository.observeLatest(), settingsRepository, clock, parkingNotification,
        // Tracking must go on when a notification can't be shown.
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default +
                CoroutineExceptionHandler { _, error -> Log.w("Parkings", "Following the parkings ended", error) },
        ),
    ) { message, error -> Log.w("Parkings", message, error) }

    /** The parking that the notification asks Home to open; null once that is done. */
    val parkingToOpen = MutableStateFlow<OpenParking?>(null)

    private val parkPinKeeper = ParkPinKeeper(
        ownData, parkPinRepository, clock, CoroutineScope(SupervisorJob() + Dispatchers.Default),
        onNewPins = parkingAnnouncer::announce, restored = RestoredLogPins(database, restoredRows),
    ) { message, error -> Log.w("ParkPins", message, error) }.also { it.lookSoon() } // a trip may have ended while the app was gone

    val trackingState = TrackingState()
    val trackingSwitch = TrackingSwitch.of(appContext)
    /** Whether a notification asks for the tracking screen; false again once that is open. */
    val isTrackingAsked = MutableStateFlow(false)

    private val adaptiveSource =
        AdaptiveSource(locationSource, fusedLocationSource, activityEstimateRepository, settingsRepository, appVisibility(appContext))
    private val stillSkippingSource = StillSkippingSource(adaptiveSource, activityEstimateRepository, settingsRepository, clock)
    val locationRecorder = LocationRecorder(
        stillSkippingSource, locRepository, trackingState, activityUpdates, parkPinKeeper, backupRefresher, settingsRepository,
    ) { message, error -> Log.w("Tracking", message, error) }
    /** The selection and playhead the Map and the Timeline share. */
    val selectionStore = SelectionStore()

    val trackingController: TrackingController = ServiceTrackingController(appContext)
    val trackingResumer = TrackingResumer(trackingSwitch, trackingState, trackingController, settingsRepository)
    val locationPrerequisites: LocationPrerequisites = AndroidLocationPrerequisites(appContext)
    val blindWatch =
        BlindWatch(trackingState, locationPrerequisites, stillSkippingSource.mayBeSilent, settingsRepository, TimeSource.Monotonic)

    val deviceEnvironment: DeviceEnvironment = AndroidDeviceEnvironment(
        appContext, DudeParkDatabase.FILE_NAME, BuildConfig.MAPLIBRE_VERSION, URI(MapLibreAdapter.STYLE_URL).host,
    )
    val exitHistory: ExitHistory = AndroidExitHistory(appContext, CrashLog.of(appContext))

    /** Where every map gets its streets when MapLibre itself couldn't load them. */
    val basemapServer = BasemapServer(networkChanges(appContext), settingsRepository, { hasNetwork(appContext) }) { timeout ->
        downloadText(URL(MapLibreAdapter.STYLE_URL), timeout)
    }

    /**
     * Own data or an opened export (the Map reads [DataSource.locs], [DataSource.estimates] and [DataSource.settings]). The import
     * lives in `imported.db` next to the database and is deleted when this is created, so it never survives a cold start.
     */
    val dataSource = DataSource(
        ownData,
        RoomImportStore(appContext, appContext.getDatabasePath(RoomImportStore.FILE_NAME).parentFile ?: appContext.filesDir),
        ExportReader(settingsSpec) { message -> Log.w("Export", message) }, documents,
        displayName = { uri -> appContext.contentResolver.displayNameOf(uri) { Log.w("Export", it) } },
        log = { message -> Log.w("Export", message) },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
    )

    private val viewedParkPins = ViewedParkPins(parkPinRepository, dataSource.current)

    /** The edits of parking marks, park pins and activity periods; all refuse while an export is open. */
    val markerActions = StoredMarkerActions(
        dataSource.parkingMarks, viewedParkPins, dataSource.classCorrections,
        onClassesChanged = parkPinKeeper::onClassesChanged, afterEdit = changeBackup::onChanged,
    )

    /** What the user adds to a parking; as [parkingActions], always to my own. */
    val parkingDetails = ParkingDetails(parkPinRepository, parkingMarkRepository, parkingPhotoRepository, changeBackup::onChanged)

    /** What the user says about the vehicles; as [parkingActions], always about my own. */
    val vehicleActions = VehicleActions(
        vehicleRepository, parkPinRepository, { parkPinRulesOf(settingsRepository.settings.value) }, clock, changeBackup::onChanged,
    )

    /** What the user says about the parkings; unlike [markerActions] it works while an export is open, on my own data. */
    val parkingActions: ParkingActions =
        StoredParkingActions(vehicleActions, parkPinRepository, parkingPhotoRepository, parkingDetails, changeBackup::onChanged)

    val pictureReader: PictureReader = ContentPictureReader(appContext.contentResolver, fileAuthorityOf(appContext)) { message, error ->
        Log.w("Pictures", message, error)
    }

    /** The analysed track of the viewed data, one for the Map and the Timeline, computed off the main thread while either is watched. */
    val trackAnalysis = TrackAnalysis(dataSource, SystemZoneClock, CoroutineScope(SupervisorJob() + Dispatchers.Default), viewedParkPins)

    /** The file name of the export being viewed, or null (the About overview shows it). */
    val importedFileName: Flow<String?> = dataSource.view.map { (it as? DataView.Imported)?.info?.fileName }

    val dataExporter = DataExporter(
        ownData,
        ExportApp(appVersion.name, appVersion.code, appVersion.commit, appVersion.databaseVersion),
        ExportDevice(deviceEnvironment.deviceModel, deviceEnvironment.apiLevel),
        Clock.systemDefaultZone(), appContext.cacheDir,
        estimateLookback = { detectionSettingsOf(settingsRepository.settings.value).estimateMaxAge },
        openOutput = { uri ->
            appContext.contentResolver.openOutputStream(uri.toUri(), "wt") ?: throw IOException("Cannot open $uri for writing")
        },
        log = { message -> Log.w("Export", message) },
    )

    /** While damage to the database is making the app restart, suspends for as long as that can take; the process ends meanwhile. */
    suspend fun outlastRestart() {
        if (isRestarting) delay(RESTART_MILLIS)
    }

    /** The user tapped the notification about a parking, which has done its work then. */
    fun openParking(request: OpenParking) {
        parkingNotification.hide()
        parkingToOpen.value = request
    }

    private companion object {
        /** Ample: between finding the damage and the end of the process are only the closing of the database and the start of Home. */
        const val RESTART_MILLIS = 5_000L
    }
}
