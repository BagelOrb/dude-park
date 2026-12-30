package com.bagelorb.dudepark.feature.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.location.LocationAccess
import com.bagelorb.dudepark.core.location.LocationPrerequisites
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.Loc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why tracking can't run (or start) right now. */
enum class TrackingProblem { PermissionDenied, ApproximateOnly, LocationOff }

/** Something the user could still allow: tracking can start without it, but doesn't work as well. */
enum class TrackingHint {
    /** The phone restricts the app in the background, and may end tracking there. */
    BackgroundRestricted,

    /** Without background location Android may not let tracking resume after it ended the app. */
    MayNotResume,

    /** Without the notification permission Android doesn't show the tracking notification. */
    NotificationHidden,
}

data class TrackingUiState(
    val isTracking: Boolean = false,
    val storedLocCount: Int = 0,
    val latestLoc: Loc? = null,
    /** The newest activity estimate, if any was recorded. */
    val latestActivity: ActivityEstimate? = null,
    /** Without the activity permission no estimates are recorded; tracking still works. */
    val activityPermissionGranted: Boolean = true,
    val problem: TrackingProblem? = null,
    /** What the user could still allow; empty until precise location is allowed, as Start asks for that first. */
    val hints: List<TrackingHint> = emptyList(),
    /** Why tracking stopped by itself, if it did. */
    val failure: TrackingFailure? = null,
    /** Why nothing is recorded although tracking is on, if so. */
    val blindness: Blindness? = null,
    /** The screen should show the system permission dialog, then call [TrackingViewModel.onPermissionPromptShown]. */
    val permissionPromptPending: Boolean = false,
    /** False until the first real state: what is not known yet is no reason for a warning. */
    val isLoaded: Boolean = false,
)

/** State and events of the tracking screen and the banner: start/stop tracking and a summary of the location log. */
class TrackingViewModel(
    repository: LocRepository,
    activityRepository: ActivityEstimateRepository,
    private val trackingState: TrackingState,
    private val controller: TrackingController,
    private val prerequisites: LocationPrerequisites,
) : ViewModel() {
    private data class Local(
        val problem: TrackingProblem? = null,
        val promptPending: Boolean = false,
        val activityGranted: Boolean = true,
        val hints: List<TrackingHint> = emptyList(),
    )

    private val local = MutableStateFlow(Local(activityGranted = prerequisites.activityRecognitionGranted(), hints = hints()))

    val uiState: StateFlow<TrackingUiState> = combine(
        repository.observeCount(),
        repository.observeLatest(),
        activityRepository.observeLatest(),
        combine(trackingState.isTracking, trackingState.failure, trackingState.blindness, ::Triple),
        local,
    ) { count, latest, activity, (tracking, failure, blindness), local ->
        // That recording already says to allow the same, with more reason.
        val hints = if (blindness == Blindness.NoBackgroundAccess) local.hints - TrackingHint.MayNotResume else local.hints
        TrackingUiState(
            tracking, count, latest, activity, local.activityGranted, local.problem, hints, failure, blindness,
            permissionPromptPending = local.promptPending, isLoaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TrackingUiState())

    init {
        // The quick settings lie over the app without pausing it, so there is no [onResumed] after a switch there.
        viewModelScope.launch { prerequisites.observeLocationEnabled().collect { onResumed() } }
    }

    /** The Start button: asks for what is missing, otherwise starts the service. What went wrong before is no longer shown. */
    fun onStartClicked() {
        trackingState.dismissFailure()
        if (prerequisites.locationAccess() != LocationAccess.Precise ||
            !prerequisites.notificationsGranted() ||
            !prerequisites.activityRecognitionGranted()
        ) {
            local.update { it.copy(promptPending = true, problem = null) }
        } else {
            startIfLocationIsOn()
        }
    }

    fun onStopClicked() = controller.stop()

    fun onPermissionPromptShown() = local.update { it.copy(promptPending = false) }

    /** The system permission dialog was closed. Denied notifications and activity recognition are tolerated; precise location isn't. */
    fun onPermissionResult() {
        local.update { it.copy(activityGranted = prerequisites.activityRecognitionGranted(), hints = hints()) }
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
            hints = hints(),
            problem = when {
                !prerequisites.isLocationEnabled() -> TrackingProblem.LocationOff
                problem == TrackingProblem.LocationOff -> null
                problem != null && prerequisites.locationAccess() == LocationAccess.Precise -> null
                else -> problem
            },
        )
    }

    private fun hints(): List<TrackingHint> = if (prerequisites.locationAccess() != LocationAccess.Precise) {
        emptyList()
    } else {
        listOfNotNull(
            TrackingHint.BackgroundRestricted.takeIf { prerequisites.backgroundRestricted() == true },
            TrackingHint.MayNotResume.takeUnless { prerequisites.backgroundLocationGranted() },
            TrackingHint.NotificationHidden.takeUnless { prerequisites.notificationsGranted() },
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
}
