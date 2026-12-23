package com.bagelorb.dudepark.app

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.net.toUri
import androidx.room.Room
import com.bagelorb.dudepark.BuildConfig
import com.bagelorb.dudepark.core.activity.ActivityUpdates
import com.bagelorb.dudepark.core.activity.GoogleActivityUpdates
import com.bagelorb.dudepark.core.backup.BackupRefresher
import com.bagelorb.dudepark.core.backup.BackupRestorer
import com.bagelorb.dudepark.core.backup.BackupTarget
import com.bagelorb.dudepark.core.backup.ContentResolverBackupFileOpener
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.DatabaseSnapshot
import com.bagelorb.dudepark.core.backup.EditBackup
import com.bagelorb.dudepark.core.backup.MediaStoreBackupEntries
import com.bagelorb.dudepark.core.backup.MediaStoreBackupTarget
import com.bagelorb.dudepark.core.backup.NoBackupTarget
import com.bagelorb.dudepark.core.backup.SharedPreferencesBackupState
import com.bagelorb.dudepark.core.backup.SnapshotBackup
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LabelRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkPinRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.RoomSettingsMirror
import com.bagelorb.dudepark.core.datasource.DataSource
import com.bagelorb.dudepark.core.datasource.DataView
import com.bagelorb.dudepark.core.datasource.ViewedParkPins
import com.bagelorb.dudepark.core.environment.AndroidDeviceEnvironment
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.export.DataExporter
import com.bagelorb.dudepark.core.export.ExportApp
import com.bagelorb.dudepark.core.export.ExportDevice
import com.bagelorb.dudepark.core.export.ExportReader
import com.bagelorb.dudepark.core.export.RoomImportStore
import com.bagelorb.dudepark.core.export.displayNameOf
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.labels.StoredLabelActions
import com.bagelorb.dudepark.core.location.AndroidLocationPrerequisites
import com.bagelorb.dudepark.core.location.FusedLocationSource
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.model.SystemZoneClock
import com.bagelorb.dudepark.core.pins.ParkPinKeeper
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.ContentResolverSettingsDocuments
import com.bagelorb.dudepark.core.settings.FileSettingsStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.core.settings.detectionSettingsOf
import com.bagelorb.dudepark.core.track.TrackAnalysis
import com.bagelorb.dudepark.feature.map.maplibre.MapLibreAdapter
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.ServiceTrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingState
import java.io.File
import java.io.IOException
import java.net.URI
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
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
    val locationSource: LocationSource = FusedLocationSource(appContext)

    private val database = Room.databaseBuilder(appContext, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build()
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

    /** My own labels and parking marks (ground truth, apart from the log). Labels change only through [labelEditor]. */
    val labelRepository: LabelRepository = RoomLabelRepository(database.labelDao())
    val parkingMarkRepository: ParkingMarkRepository = RoomParkingMarkRepository(database.parkingMarkDao(), clock)

    /** Label edits with undo and redo. Restore and opening or closing an import clear its history. */
    val labelEditor = LabelEditor(database, clock, readOnly = ::viewingImport) {
        detectionSettingsOf(settingsRepository.settings.value).maxGap
    }
    private val activityUpdates: ActivityUpdates = GoogleActivityUpdates(appContext, ActivityEstimateReceiver::class.java)

    // Backup copy in Documents/DudePark/, and restoring from it by merging. Android 11+ only: the snapshot uses
    // `VACUUM INTO`, which needs SQLite 3.27, and Android 10 (API 29) ships 3.22.
    val backupAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val backupState = SharedPreferencesBackupState.of(appContext)
    private val backupTarget: BackupTarget = if (backupAvailable) {
        val entries = MediaStoreBackupEntries(appContext.contentResolver) { message, error -> Log.w("Backup", message, error) }
        MediaStoreBackupTarget(entries, backupState)
    } else {
        NoBackupTarget
    }
    private val backup = SnapshotBackup(DatabaseSnapshot(database, File(appContext.cacheDir, "backup/snapshot.db")), backupTarget) {
        settingsRepository.flushMirror()
    }
    private val backupRefresher =
        BackupRefresher(backup, clock, settingsRepository, backupState.takeIf { backupAvailable }) { message, error ->
            Log.w("Backup", message, error)
        }
    val databaseRestore: DatabaseRestore = BackupRestorer(
        appContext, database, ContentResolverBackupFileOpener(appContext.contentResolver), File(appContext.cacheDir, "restore"),
        log = { message, error -> Log.w("Backup", message, error) },
        replacing = { block ->
            labelEditor.replaceData(block)
            parkPinKeeper.startOver() // a restored pin may be one that a trip in my log has left from
        },
    )

    val parkPinRepository: ParkPinRepository = RoomParkPinRepository(database.parkPinDao(), clock)
    private val parkPinKeeper = ParkPinKeeper(
        locRepository, activityEstimateRepository, parkPinRepository, settingsRepository, clock,
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    ) { message, error -> Log.w("ParkPins", message, error) }.also { it.lookSoon() } // a trip may have ended while the app was gone

    val trackingState = TrackingState()
    val locationRecorder = LocationRecorder(
        locationSource, locRepository, trackingState, activityUpdates, parkPinKeeper, backupRefresher, settingsRepository,
    ) { message, error -> Log.w("Tracking", message, error) }
    /** The selection and playhead the Map and the Timeline share. */
    val selectionStore = SelectionStore()

    private val editBackup = EditBackup(
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
        delay = { Duration.ofSeconds(settingsRepository.settings.value[SettingKeys.BACKUP_AFTER_EDIT_SECONDS].toLong()) },
        isTracking = { trackingState.isTracking.value },
        backUp = backupRefresher::backUpNow,
    )
    val trackingController: TrackingController = ServiceTrackingController(appContext)
    val locationPrerequisites: LocationPrerequisites = AndroidLocationPrerequisites(appContext)

    val deviceEnvironment: DeviceEnvironment = AndroidDeviceEnvironment(
        appContext, DudeParkDatabase.FILE_NAME, BuildConfig.MAPLIBRE_VERSION, URI(MapLibreAdapter.STYLE_URL).host,
    )

    private val ownData = OwnData(locRepository, activityEstimateRepository, labelRepository, parkingMarkRepository, settingsRepository)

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
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), onViewChanged = labelEditor::clearHistory,
    )

    private val viewedParkPins = ViewedParkPins(parkPinRepository, dataSource.current)

    /** The edits of labels (through [labelEditor]), parking marks and park pins; all refuse while an export is open. */
    val labelActions = StoredLabelActions(labelEditor, dataSource.parkingMarks, viewedParkPins, editBackup::onDataEdited)

    /** The analysed track of the viewed data, one for both tabs, computed off the main thread while either is watched. */
    val trackAnalysis = TrackAnalysis(dataSource, SystemZoneClock, CoroutineScope(SupervisorJob() + Dispatchers.Default), viewedParkPins)

    /** While an import is open, the labels on screen are the sender's: nothing may be edited. */
    private fun viewingImport(): Boolean = dataSource.view.value is DataView.Imported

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
}
