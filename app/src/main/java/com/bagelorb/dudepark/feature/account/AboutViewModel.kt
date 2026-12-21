package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.backup.BackupState
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AboutUiState(
    val data: AboutData,
    /** Whether this Android version keeps a backup copy in `Documents/DudePark/` (Android 11+). */
    val backupAvailable: Boolean = true,
    /** A backup file is being merged into the database. */
    val restoreInProgress: Boolean = false,
    /** Outcome of the last restore, if any since the app started. */
    val restoreResult: RestoreResult? = null,
)

/**
 * State and events of the About tab: the overview values from their sources, and *Restore from backup*
 * (until [T14](docs/specs/data-export.md) moves it to Account › Data).
 */
class AboutViewModel(
    fixes: LocationFixRepository,
    estimates: ActivityEstimateRepository,
    private val prerequisites: LocationPrerequisites,
    private val restore: DatabaseRestore,
    private val version: AppVersion,
    private val settings: SettingsRepository,
    private val backupState: BackupState,
    private val environment: DeviceEnvironment,
    private val backupAvailable: Boolean,
) : ViewModel() {
    /** The values that are read on demand, not observed: re-read when the screen resumes. */
    private data class Snapshot(
        val permissions: PermissionStates,
        val playServicesVersion: String?,
        val activityRecognition: ActivityRecognitionStatus,
        val databaseSizeBytes: Long?,
        val lastBackupAt: Instant?,
    )

    private data class Local(
        val snapshot: Snapshot,
        val restoreInProgress: Boolean = false,
        val restoreResult: RestoreResult? = null,
    )

    private val local = MutableStateFlow(Local(readSnapshot()))

    private val observed = combine(fixes.observeCount(), estimates.observeCount(), fixes.observeOldest()) { fixCount, estimateCount, oldest ->
        Triple(fixCount, estimateCount, oldest?.time)
    }

    val uiState: StateFlow<AboutUiState> = combine(observed, local) { (fixCount, estimateCount, oldestFix), local ->
        AboutUiState(data(local.snapshot, fixCount, estimateCount, oldestFix), backupAvailable, local.restoreInProgress, local.restoreResult)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AboutUiState(data(local.value.snapshot, 0, 0, null), backupAvailable))

    /** The screen came to the foreground: permissions may have changed in the system settings meanwhile. */
    fun onResumed() = local.update { it.copy(snapshot = readSnapshot()) }

    /** The system file picker returned (null: cancelled). Merges the chosen backup file into the database. */
    fun onBackupFilePicked(uri: String?) {
        if (uri == null || local.value.restoreInProgress) return
        local.update { it.copy(restoreInProgress = true) }
        viewModelScope.launch {
            val result = restore.restore(uri)
            local.update { it.copy(restoreInProgress = false, restoreResult = result) }
        }
    }

    private fun readSnapshot(): Snapshot {
        val permissions = PermissionStates(
            prerequisites.locationAccess(), prerequisites.backgroundLocationGranted(),
            prerequisites.notificationsGranted(), prerequisites.activityRecognitionGranted(),
        )
        val activityRecognition = when {
            !environment.playServicesAvailable() -> ActivityRecognitionStatus.NoPlayServices
            !permissions.activityRecognition -> ActivityRecognitionStatus.NotGranted
            else -> ActivityRecognitionStatus.Available
        }
        return Snapshot(
            permissions, environment.playServicesVersion(), activityRecognition, environment.databaseSizeBytes(), backupState.lastBackupAt,
        )
    }

    private fun data(snapshot: Snapshot, fixCount: Int, estimateCount: Int, oldestFix: Instant?) = AboutData(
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
        fixCount = fixCount,
        estimateCount = estimateCount,
        oldestFix = oldestFix,
        databaseSizeBytes = snapshot.databaseSizeBytes,
        lastBackupAt = snapshot.lastBackupAt,
    )

    companion object {
        fun factory(
            fixes: LocationFixRepository,
            estimates: ActivityEstimateRepository,
            prerequisites: LocationPrerequisites,
            restore: DatabaseRestore,
            version: AppVersion,
            settings: SettingsRepository,
            backupState: BackupState,
            environment: DeviceEnvironment,
            backupAvailable: Boolean,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AboutViewModel(fixes, estimates, prerequisites, restore, version, settings, backupState, environment, backupAvailable) }
        }
    }
}
