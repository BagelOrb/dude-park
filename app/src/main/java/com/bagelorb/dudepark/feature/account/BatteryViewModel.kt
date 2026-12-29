package com.bagelorb.dudepark.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.environment.DeviceEnvironment
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsRepository
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the last 24 hours of recording took, or null until it is counted. */
data class BatteryUiState(val use: BatteryUse, val polledLocs: Int, val estimates: Int)

/** State of the battery use screen: counts what the log holds of the last 24 hours, each time the screen comes up. */
class BatteryViewModel(
    private val locs: LocRepository,
    private val estimates: ActivityEstimateRepository,
    private val environment: DeviceEnvironment,
    private val settings: SettingsRepository,
    private val clock: Clock,
) : ViewModel() {
    private val state = MutableStateFlow<BatteryUiState?>(null)
    val uiState: StateFlow<BatteryUiState?> = state.asStateFlow()

    fun onResumed() {
        viewModelScope.launch {
            val now = clock.instant()
            val lastDay = TimeWindow((now - Duration.ofDays(1)).toEpochMilli(), now.toEpochMilli())
            var polled = 0
            locs.readInChunks(lastDay, CHUNK_SIZE) { chunk -> polled += chunk.count { it.provider != Loc.REPEATED } }
            val estimated = estimates.count(lastDay)
            val current = settings.settings.value
            val costs = BatteryCosts(current[SettingKeys.BATTERY_MAH_PER_LOC], current[SettingKeys.BATTERY_MAH_PER_ESTIMATE])
            val capacity = environment.batteryCapacityMah() ?: current[SettingKeys.BATTERY_CAPACITY_MAH]
            state.value = BatteryUiState(batteryUseOf(polled, estimated, costs, capacity), polled, estimated)
        }
    }

    private companion object {
        const val CHUNK_SIZE = 1000
    }
}
