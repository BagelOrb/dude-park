package com.bagelorb.dudepark.feature.tracking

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
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.AppVersion
import com.bagelorb.dudepark.core.model.LocationFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why tracking can't run (or start) right now. */
enum class TrackingProblem { PermissionDenied, ApproximateOnly, LocationOff }

data class TrackingUiState(
    val isTracking: Boolean = false,
    val storedFixCount: Int = 0,
    val latestFix: LocationFix? = null,
    /** The newest activity estimate, if any was recorded. */
    val latestActivity: ActivityEstimate? = null,
    /** Without the activity permission no estimates are recorded; tracking still works. */
    val activityPermissionGranted: Boolean = true,
    val problem: TrackingProblem? = null,
    /** Why tracking stopped by itself, if it did. */
    val failure: TrackingFailure? = null,
    /** The screen should show the system permission dialog, then call [TrackingViewModel.onPermissionPromptShown]. */
    val permissionPromptPending: Boolean = false,
    /** A backup file is being merged into the database. */
    val restoreInProgress: Boolean = false,
    /** Outcome of the last restore, if any since the app started. */
    val restoreResult: RestoreResult? = null,
    /** Shown in the footer. */
    val version: AppVersion? = null,
)

/** State and events of the home screen: start/stop tracking and a summary of the location log. */
class TrackingViewModel(
    repository: LocationFixRepository,
    activityRepository: ActivityEstimateRepository,
    trackingState: TrackingState,
    private val controller: TrackingController,
    private val prerequisites: LocationPrerequisites,
    private val restore: DatabaseRestore,
    private val version: AppVersion,
) : ViewModel() {
    private data class Local(
        val problem: TrackingProblem? = null,
        val promptPending: Boolean = false,
        val activityGranted: Boolean = true,
        val restoreInProgress: Boolean = false,
        val restoreResult: RestoreResult? = null,
    )

    private val local = MutableStateFlow(Local(activityGranted = prerequisites.activityRecognitionGranted()))

    val uiState: StateFlow<TrackingUiState> = combine(
        repository.observeCount(),
        repository.observeLatest(),
        activityRepository.observeLatest(),
        combine(trackingState.isTracking, trackingState.failure) { tracking, failure -> tracking to failure },
        local,
    ) { count, latest, activity, (tracking, failure), local ->
        TrackingUiState(
            tracking, count, latest, activity, local.activityGranted, local.problem, failure, local.promptPending,
            local.restoreInProgress, local.restoreResult, version,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TrackingUiState(version = version))

    /** The Start button: asks for what is missing, otherwise starts the service. */
    fun onStartClicked() {
        if (prerequisites.locationAccess() != LocationAccess.Precise ||
            !prerequisites.notificationsGranted() ||
            !prerequisites.activityRecognitionGranted()
        ) {
            local.update { it.copy(promptPending = true) }
        } else {
            startIfLocationIsOn()
        }
    }

    fun onStopClicked() = controller.stop()

    /** The system file picker returned (null: cancelled). Merges the chosen backup file into the database. */
    fun onBackupFilePicked(uri: String?) {
        if (uri == null || local.value.restoreInProgress) return
        local.update { it.copy(restoreInProgress = true) }
        viewModelScope.launch {
            val result = restore.restore(uri)
            local.update { it.copy(restoreInProgress = false, restoreResult = result) }
        }
    }

    fun onPermissionPromptShown() = local.update { it.copy(promptPending = false) }

    /** The system permission dialog was closed. Denied notifications and activity recognition are tolerated; precise location isn't. */
    fun onPermissionResult() {
        local.update { it.copy(activityGranted = prerequisites.activityRecognitionGranted()) }
        when (prerequisites.locationAccess()) {
            LocationAccess.Precise -> startIfLocationIsOn()
            LocationAccess.ApproximateOnly -> local.update { it.copy(problem = TrackingProblem.ApproximateOnly) }
            LocationAccess.None -> local.update { it.copy(problem = TrackingProblem.PermissionDenied) }
        }
    }

    /** The screen came to the foreground: the system settings may have changed meanwhile. */
    fun onResumed() = local.update { current ->
        val problem = current.problem
        current.copy(
            activityGranted = prerequisites.activityRecognitionGranted(),
            problem = when {
                !prerequisites.isLocationEnabled() -> TrackingProblem.LocationOff
                problem == TrackingProblem.LocationOff -> null
                problem != null && prerequisites.locationAccess() == LocationAccess.Precise -> null
                else -> problem
            },
        )
    }

    private fun startIfLocationIsOn() {
        if (prerequisites.isLocationEnabled()) {
            local.update { it.copy(problem = null) }
            controller.start()
        } else {
            local.update { it.copy(problem = TrackingProblem.LocationOff) }
        }
    }

    companion object {
        fun factory(
            repository: LocationFixRepository,
            activityRepository: ActivityEstimateRepository,
            trackingState: TrackingState,
            controller: TrackingController,
            prerequisites: LocationPrerequisites,
            restore: DatabaseRestore,
            version: AppVersion,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer { TrackingViewModel(repository, activityRepository, trackingState, controller, prerequisites, restore, version) }
        }
    }
}
