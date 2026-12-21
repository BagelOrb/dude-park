package com.bagelorb.dudepark.feature.tracking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.location.FixResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class GpsStatus {
    Idle,
    WaitingForPermission,
    ApproximateOnly,
    PermissionDenied,
    GpsOff,
    Searching,
    FixReceived,
    NoFix,
    TimedOut,
}

data class GpsCheckUiState(
    val status: GpsStatus = GpsStatus.Idle,
    val fix: LocationFix? = null,
    val fixAgeSeconds: Long? = null,
    val isSearching: Boolean = false,
    /** The screen should show the system permission dialog, then call [GpsCheckViewModel.onPermissionPromptShown]. */
    val permissionPromptPending: Boolean = false,
)

/** State and events of the GPS check screen: one search for a fix at a time, with the `tracking.gpsSearchTimeoutSeconds` timeout. */
class GpsCheckViewModel(
    private val source: LocationSource,
    private val clock: Clock,
    private val settings: SettingsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(GpsCheckUiState())
    val uiState: StateFlow<GpsCheckUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        search(promptForPermission = true, showLastKnown = true)
    }

    /** The Refresh button. Ignored while a search is running. */
    fun refresh() = search(promptForPermission = true, showLastKnown = false)

    fun onPermissionPromptShown() = _uiState.update { it.copy(permissionPromptPending = false) }

    /** The system permission dialog was closed; checks what was granted. */
    fun onPermissionResult() = search(promptForPermission = false, showLastKnown = true)

    private fun search(promptForPermission: Boolean, showLastKnown: Boolean) {
        if (searchJob?.isActive == true) return
        searchJob = viewModelScope.launch {
            if (showLastKnown) source.lastKnownFix()?.let(::showFix)
            _uiState.update { it.copy(status = GpsStatus.Searching, isSearching = true, permissionPromptPending = false) }
            val result = withTimeoutOrNull(settings.settings.value.int(SettingKeys.GPS_SEARCH_TIMEOUT_SECONDS) * 1000L) { source.currentFix() }
            _uiState.update { applyResult(it, result, promptForPermission) }
        }
    }

    private fun applyResult(state: GpsCheckUiState, result: FixResult?, promptForPermission: Boolean): GpsCheckUiState {
        val done = state.copy(isSearching = false)
        return when (result) {
            null -> done.copy(status = GpsStatus.TimedOut)
            is FixResult.Fix -> done.withFix(result.fix).copy(status = GpsStatus.FixReceived)
            FixResult.GpsOff -> done.copy(status = GpsStatus.GpsOff)
            FixResult.NoFix -> done.copy(status = GpsStatus.NoFix)
            is FixResult.PermissionMissing -> done.copy(
                status = when {
                    result.approximateOnly -> GpsStatus.ApproximateOnly
                    promptForPermission -> GpsStatus.WaitingForPermission
                    else -> GpsStatus.PermissionDenied
                },
                permissionPromptPending = promptForPermission,
            )
        }
    }

    private fun showFix(fix: LocationFix) = _uiState.update { it.withFix(fix) }

    private fun GpsCheckUiState.withFix(fix: LocationFix) =
        copy(fix = fix, fixAgeSeconds = Duration.between(fix.time, clock.instant()).seconds)

    companion object {
        fun factory(source: LocationSource, clock: Clock, settings: SettingsRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { GpsCheckViewModel(source, clock, settings) }
        }
    }
}
