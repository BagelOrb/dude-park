package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.backup.BackupKind
import com.bagelorb.dudepark.core.backup.BackupState
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.exits.ExitHistory
import com.bagelorb.dudepark.core.exits.PastExits
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class AboutUiState(
    val data: AboutData,
    /** Null until they are read. */
    val pastExits: PastExits?,
)

/** State of the About screen: the overview values from their sources. */
@Suppress("LongParameterList") // the sources of the overview, each its own dependency
class AboutViewModel(
    locs: LocRepository,
    estimates: ActivityEstimateRepository,
    parkingMarks: ParkingMarkRepository,
    private val prerequisites: LocationPrerequisites,
    private val version: AppVersion,
    private val settings: SettingsRepository,
    private val backupState: BackupState,
    private val environment: DeviceEnvironment,
    exitHistory: ExitHistory,
    /** The file name of the open export, or null. */
    importedFile: Flow<String?>,
) : ViewModel() {
    /** The values that are read on demand, not observed: re-read when the screen resumes. */
    private data class Snapshot(
        val permissions: PermissionStates,
        val playServicesVersion: String?,
        val activityRecognition: ActivityRecognitionStatus,
        val databaseSizeBytes: Long?,
        val lastBackupAt: Instant?,
        val lastFullBackupAt: Instant?,
    )

    private data class Counts(val locs: Int, val estimates: Int, val parkingMarks: Int)

    private data class Observed(val counts: Counts, val oldestLoc: Instant?, val importedFile: String?)

    private val snapshot = MutableStateFlow(readSnapshot())

    private val counts = combine(locs.observeCount(), estimates.observeCount(), parkingMarks.observeCount(), ::Counts)

    private val observed = combine(counts, locs.observeOldest(), importedFile) { counts, oldest, imported ->
        Observed(counts, oldest?.time, imported)
    }

    /** Read once: a new exit ends this screen too. */
    private val pastExits = flow {
        emit(null)
        emit(exitHistory.read())
    }

    val uiState: StateFlow<AboutUiState> = combine(observed, snapshot, pastExits) { observed, snapshot, pastExits ->
        AboutUiState(data(snapshot, observed), pastExits)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AboutUiState(data(snapshot.value, Observed(Counts(0, 0, 0), null, null)), null))

    /** The screen came to the foreground: permissions may have changed in the system settings meanwhile. */
    fun onResumed() = snapshot.update { readSnapshot() }

    private fun readSnapshot(): Snapshot {
        val permissions = PermissionStates(
            prerequisites.locationAccess(), prerequisites.backgroundLocationGranted(),
            prerequisites.notificationsGranted(), prerequisites.activityRecognitionGranted(),
            prerequisites.backgroundRestricted(),
        )
        val activityRecognition = when {
            !environment.playServicesAvailable() -> ActivityRecognitionStatus.NoPlayServices
            !permissions.activityRecognition -> ActivityRecognitionStatus.NotGranted
            else -> ActivityRecognitionStatus.Available
        }
        return Snapshot(
            permissions, environment.playServicesVersion(), activityRecognition, environment.databaseSizeBytes(), backupState.lastBackupAt,
            backupState.copies(BackupKind.FULL).firstOrNull()?.madeAt,
        )
    }

    private fun data(snapshot: Snapshot, observed: Observed) = AboutData(
        version = version,
        settingsVersion = settings.settings.value.spec.version,
        installId = backupState.installId,
        deviceModel = environment.deviceModel,
        androidRelease = environment.androidRelease,
        apiLevel = environment.apiLevel,
        playServicesVersion = snapshot.playServicesVersion,
        activityRecognition = snapshot.activityRecognition,
        maplibreVersion = environment.maplibreVersion,
        tilesHost = environment.tilesHost,
        permissions = snapshot.permissions,
        locCount = observed.counts.locs,
        estimateCount = observed.counts.estimates,
        parkingMarkCount = observed.counts.parkingMarks,
        oldestLoc = observed.oldestLoc,
        databaseSizeBytes = snapshot.databaseSizeBytes,
        lastBackupAt = snapshot.lastBackupAt,
        lastFullBackupAt = snapshot.lastFullBackupAt,
        importedFile = observed.importedFile,
    )
}
