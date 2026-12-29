package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class MyLocationUiState(
    /** Where the phone was when it was last looked for here. */
    val loc: Loc? = null,
    val isSearching: Boolean = false,
    /** The screen should show the system permission dialog, then call [MyLocationViewModel.onPermissionPromptShown]. */
    val permissionPromptPending: Boolean = false,
)

/** What came of looking for the phone. */
sealed interface MyLocationAnswer {
    /** The map should go to [loc]. */
    data class Found(val loc: Loc) : MyLocationAnswer

    /** Why there is no new loc. */
    enum class Problem : MyLocationAnswer { DENIED, APPROXIMATE_ONLY, GPS_OFF, NOT_FOUND }
}

/**
 * The button that brings a map to the phone: at once to the newest loc there is, of the platform or recorded ([latestLoc]), and then to a
 * new one, which may take up to `tracking.gpsSearchTimeoutSeconds`.
 */
class MyLocationViewModel(
    private val location: LocationSource,
    private val latestLoc: Flow<Loc?>,
    private val settings: SettingsAccess,
) : ViewModel() {
    private val state = MutableStateFlow(MyLocationUiState())
    val uiState: StateFlow<MyLocationUiState> = state.asStateFlow()

    private val found = MutableSharedFlow<MyLocationAnswer>(extraBufferCapacity = 8)

    /** Each to be acted on once; what comes while nobody looks is lost. */
    val answers: SharedFlow<MyLocationAnswer> = found.asSharedFlow()

    private var search: Job? = null

    /** The button. While a search runs it starts again. */
    fun locate() = locate(asksPermission = true)

    fun onPermissionPromptShown() = state.update { it.copy(permissionPromptPending = false) }

    /** The system permission dialog was closed. */
    fun onPermissionResult() = locate(asksPermission = false)

    /** The user moved the map or left it, so a loc that comes later must not move it. */
    fun stop() {
        search?.cancel()
        state.update { it.copy(isSearching = false) }
    }

    private fun locate(asksPermission: Boolean) {
        stop()
        search = viewModelScope.launch {
            state.update { it.copy(isSearching = true) }
            listOfNotNull(location.lastKnownLoc(), latestLoc.first()).maxByOrNull { it.time }?.let { goTo(it) }
            val timeoutSeconds = settings.settings.value[SettingKeys.GPS_SEARCH_TIMEOUT_SECONDS]
            val result = withTimeoutOrNull(timeoutSeconds * 1000L) { location.currentLoc() }
            state.update { it.copy(isSearching = false) }
            when (result) {
                is LocResult.Received -> goTo(result.loc)
                is LocResult.PermissionMissing -> when {
                    asksPermission -> state.update { it.copy(permissionPromptPending = true) }
                    result.approximateOnly -> found.emit(MyLocationAnswer.Problem.APPROXIMATE_ONLY)
                    else -> found.emit(MyLocationAnswer.Problem.DENIED)
                }
                LocResult.GpsOff -> found.emit(MyLocationAnswer.Problem.GPS_OFF)
                LocResult.NoLoc, null -> found.emit(MyLocationAnswer.Problem.NOT_FOUND)
            }
        }
    }

    private suspend fun goTo(loc: Loc) {
        state.update { it.copy(loc = loc) }
        found.emit(MyLocationAnswer.Found(loc))
    }
}
