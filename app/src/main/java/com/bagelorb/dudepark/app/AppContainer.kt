package com.bagelorb.dudepark.app

import android.content.Context
import android.os.Build
import android.util.Log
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
import com.bagelorb.dudepark.core.backup.MediaStoreBackupEntries
import com.bagelorb.dudepark.core.backup.MediaStoreBackupTarget
import com.bagelorb.dudepark.core.backup.NoBackupTarget
import com.bagelorb.dudepark.core.backup.SharedPreferencesBackupState
import com.bagelorb.dudepark.core.backup.SnapshotBackup
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomLocationFixRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.location.FusedLocationSource
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.location.AndroidLocationPrerequisites
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.environment.AndroidDeviceEnvironment
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.settings.ContentResolverSettingsDocuments
import com.bagelorb.dudepark.core.settings.FileSettingsStore
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.core.settings.SettingsSpec
import com.bagelorb.dudepark.feature.map.MapLibreAdapter
import com.bagelorb.dudepark.feature.tracking.LocationRecorder
import com.bagelorb.dudepark.feature.tracking.ServiceTrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingController
import com.bagelorb.dudepark.feature.tracking.TrackingState
import java.io.File
import java.net.URI
import java.time.Clock

/** Manual dependency injection: builds and holds the app's long-lived objects. */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val appVersion = AppVersion(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, DudeParkDatabase.VERSION, BuildConfig.GIT_SHA)

    val clock: Clock = Clock.systemUTC()

    /** The one settings repository: defaults from `assets/settings/defaults.json`, the user's changes in `filesDir/settings.json`. */
    val settingsRepository = SettingsRepository(
        SettingsSpec.parse(appContext.assets.open("settings/defaults.json").use { it.readBytes().toString(Charsets.UTF_8) }),
        FileSettingsStore(File(appContext.filesDir, "settings.json")),
        ContentResolverSettingsDocuments(appContext.contentResolver),
    ) { message -> Log.w("Settings", message) }

    val locationSource: LocationSource = FusedLocationSource(appContext)

    private val database = Room.databaseBuilder(appContext, DudeParkDatabase::class.java, DudeParkDatabase.FILE_NAME).build()
    val locationFixRepository: LocationFixRepository = RoomLocationFixRepository(database.locationFixDao())

    val activityEstimateRepository: ActivityEstimateRepository = RoomActivityEstimateRepository(database.activityEstimateDao())
    private val activityUpdates: ActivityUpdates = GoogleActivityUpdates(appContext, ActivityEstimateReceiver::class.java)

    // Backup copy in Documents/DudePark/, and restoring from it by merging. Android 11+ only: the snapshot uses
    // `VACUUM INTO`, which needs SQLite 3.27, and Android 10 (API 29) ships 3.22.
    val backupAvailable: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
    val backupState = SharedPreferencesBackupState.of(appContext)
    private val backupTarget: BackupTarget = if (backupAvailable) {
        MediaStoreBackupTarget(MediaStoreBackupEntries(appContext.contentResolver), backupState)
    } else {
        NoBackupTarget
    }
    private val backup = SnapshotBackup(DatabaseSnapshot(database, File(appContext.cacheDir, "backup/snapshot.db")), backupTarget)
    private val backupRefresher = BackupRefresher(backup, clock, settingsRepository, backupState.takeIf { backupAvailable }) { message, error -> Log.w("Backup", message, error) }
    val databaseRestore: DatabaseRestore = BackupRestorer(
        appContext, database, ContentResolverBackupFileOpener(appContext.contentResolver), File(appContext.cacheDir, "restore"),
    )

    val trackingState = TrackingState()
    val locationRecorder = LocationRecorder(locationSource, locationFixRepository, trackingState, activityUpdates, backupRefresher, settingsRepository)
    val trackingController: TrackingController = ServiceTrackingController(appContext)
    val locationPrerequisites: LocationPrerequisites = AndroidLocationPrerequisites(appContext)

    val deviceEnvironment: DeviceEnvironment = AndroidDeviceEnvironment(
        appContext, DudeParkDatabase.FILE_NAME, BuildConfig.MAPLIBRE_VERSION, URI(MapLibreAdapter.STYLE_URL).host,
    )
}
