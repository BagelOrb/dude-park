package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.SettingsRepository
import com.bagelorb.dudepark.domain.detection.DetectionSettings
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.filterInaccurate
import com.bagelorb.dudepark.domain.detection.mergeStationaryPeriods
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

/** The filters of explore mode: the `map.*` settings, plus the detection settings the Filters sheet edits. */
data class MapFilters(
    /** The part of the log to show; the time window is applied before merging. */
    val time: TimeFilter,
    /** Segment the track into stops and moves and merge the stops into one point each (`mergeStationaryPeriods`). */
    val mergeStationary: Boolean,
    /** Hide fixes with no accuracy or an accuracy worse than [accuracyLimitMeters] (`filterInaccurate`), before merging. */
    val hideInaccurate: Boolean,
    /** The worst accuracy in metres that is still shown while [hideInaccurate] is on. */
    val accuracyLimitMeters: Int,
    /** The significance level α of the statistical tests of merging, in percent. */
    val significancePercent: Double,
)

/** The filters the [settings] describe (the time filter is the one of the settings; the ViewModel replaces it while a window loads). */
fun mapFiltersOf(settings: Settings) = MapFilters(
    time = timeFilterOf(settings),
    mergeStationary = settings.bool(SettingKeys.MAP_MERGE_STATIONARY),
    hideInaccurate = settings.bool(SettingKeys.MAP_HIDE_INACCURATE),
    accuracyLimitMeters = settings.int(SettingKeys.ACCURACY_LIMIT_METERS),
    significancePercent = settings.double(SettingKeys.SIGNIFICANCE_PERCENT),
)

/**
 * [features] is null until the location log has been read the first time. They belong to [filters]`.time`: a state never pairs a
 * new time filter with the features of the previous one. [logIsEmpty] tells an empty log from a range without fixes.
 */
data class MapUiState(
    val features: MapFeatures? = null,
    val filters: MapFilters,
    val logIsEmpty: Boolean = false,
)

/**
 * The location log, inside the chosen time range, as map features; follows the log, so new fixes appear while the map is open.
 * The filters are settings (`map.*`, `detection.*`), so they survive a restart and follow a change made in the Settings screen.
 */
class MapViewModel(
    private val repository: LocationFixRepository,
    private val activityRepository: ActivityEstimateRepository,
    private val settings: SettingsRepository,
    private val clock: Clock = Clock.systemDefaultZone(),
    /** Where the segmentation runs: it is O(m²) in the fixes of a block, so not on the main thread. */
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
    // The window is computed each time the time filter changes or the collection starts, not every minute.
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MapUiState> = settings.settings
        .map { timeFilterOf(it) to DetectionSettings.from(it).estimateMaxAge }
        .distinctUntilChanged()
        .flatMapLatest { (time, estimateMaxAge) ->
            val window = time.window(clock)
            combine(
                repository.observeBetween(window),
                activityRepository.observeBetween(window, estimateMaxAge),
                settings.settings,
                repository.observeCount(),
            ) { fixes, estimates, current, count ->
                val detection = DetectionSettings.from(current)
                val filters = mapFiltersOf(current).copy(time = time)
                // The order: time window (in the query), then merging (which sees the inaccurate fixes as evidence but doesn't show them), then
                // hiding for the display. Without merging, hiding filters the fixes as before.
                val accuracyLimit = if (filters.hideInaccurate) detection.accuracyLimitMeters else null
                val trackPoints = withContext(computeDispatcher) {
                    if (filters.mergeStationary) {
                        mergeStationaryPeriods(fixes, detection, accuracyLimit, estimates)
                    } else {
                        val shown = if (accuracyLimit != null) filterInaccurate(fixes, accuracyLimit) else fixes
                        shown.map { TrackPoint.Single(it) }
                    }
                }
                MapUiState(buildMapFeatures(trackPoints, estimates, detection.estimateMaxAge), filters, logIsEmpty = count == 0)
            }
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            MapUiState(filters = mapFiltersOf(settings.settings.value)),
        )

    /** Today's date in the device zone, for the date picker. */
    fun today(): LocalDate = LocalDate.now(clock)

    fun setMergeStationary(enabled: Boolean) {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, enabled)
    }

    fun setHideInaccurate(enabled: Boolean) {
        settings.set(SettingKeys.MAP_HIDE_INACCURATE, enabled)
    }

    fun setAccuracyLimit(meters: Int) {
        settings.set(SettingKeys.ACCURACY_LIMIT_METERS, meters)
    }

    fun setSignificance(percent: Double) {
        settings.set(SettingKeys.SIGNIFICANCE_PERCENT, percent)
    }

    fun setTimeFilter(filter: TimeFilter) {
        // One update, so no state pairs the Custom preset with the previous dates.
        settings.update(filter.toSettingValues())
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(
            repository: LocationFixRepository,
            activityRepository: ActivityEstimateRepository,
            settings: SettingsRepository,
            clock: Clock = Clock.systemDefaultZone(),
            computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { MapViewModel(repository, activityRepository, settings, clock, computeDispatcher) }
            }
    }
}
