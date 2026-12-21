package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.backup.DatabaseRestore
import com.bagelorb.dudepark.core.backup.RestoreResult
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.AppVersion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The current state of the permissions the app uses. Notifications are always true below Android 13 and
 * activity recognition below Android 10, where no runtime permission exists.
 */
data class PermissionStates(
    val location: LocationAccess,
    val notifications: Boolean,
    val activityRecognition: Boolean,
)

data class AboutUiState(
    val version: AppVersion,
    val permissions: PermissionStates,
    val fixCount: Int = 0,
    val estimateCount: Int = 0,
    /** Whether this Android version keeps a backup copy in `Documents/DudePark/` (Android 11+). */
    val backupAvailable: Boolean = true,
    /** A backup file is being merged into the database. */
    val restoreInProgress: Boolean = false,
    /** Outcome of the last restore, if any since the app started. */
    val restoreResult: RestoreResult? = null,
)

/** State and events of the About tab: version, permission states, data counts and *Restore from backup*. */
class AboutViewModel(
    fixes: LocationFixRepository,
    estimates: ActivityEstimateRepository,
    private val prerequisites: LocationPrerequisites,
    private val restore: DatabaseRestore,
    private val version: AppVersion,
    private val backupAvailable: Boolean,
) : ViewModel() {
    private data class Local(
        val permissions: PermissionStates,
        val restoreInProgress: Boolean = false,
        val restoreResult: RestoreResult? = null,
    )

    private val local = MutableStateFlow(Local(readPermissions()))

    val uiState: StateFlow<AboutUiState> = combine(fixes.observeCount(), estimates.observeCount(), local) { fixCount, estimateCount, local ->
        AboutUiState(
            version, local.permissions, fixCount, estimateCount, backupAvailable, local.restoreInProgress, local.restoreResult,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AboutUiState(version, local.value.permissions, backupAvailable = backupAvailable))

    /** The screen came to the foreground: permissions may have changed in the system settings meanwhile. */
    fun onResumed() = local.update { it.copy(permissions = readPermissions()) }

    /** The system file picker returned (null: cancelled). Merges the chosen backup file into the database. */
    fun onBackupFilePicked(uri: String?) {
        if (uri == null || local.value.restoreInProgress) return
        local.update { it.copy(restoreInProgress = true) }
        viewModelScope.launch {
            val result = restore.restore(uri)
            local.update { it.copy(restoreInProgress = false, restoreResult = result) }
        }
    }

    private fun readPermissions() = PermissionStates(
        prerequisites.locationAccess(), prerequisites.notificationsGranted(), prerequisites.activityRecognitionGranted(),
    )

    companion object {
        fun factory(
            fixes: LocationFixRepository,
            estimates: ActivityEstimateRepository,
            prerequisites: LocationPrerequisites,
            restore: DatabaseRestore,
            version: AppVersion,
            backupAvailable: Boolean,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { AboutViewModel(fixes, estimates, prerequisites, restore, version, backupAvailable) }
        }
    }
}
