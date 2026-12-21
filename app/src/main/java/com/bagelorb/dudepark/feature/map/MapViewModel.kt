package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.mergeStationaryPeriods
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

/** The filters of explore mode. */
data class MapFilters(
    /** The part of the log to show; the time window is applied before merging. */
    val time: TimeFilter = TimeFilter.Last24Hours,
    /** Merge periods of standing still into one point (`mergeStationaryPeriods`). */
    val mergeStationary: Boolean = true,
)

/**
 * [features] is null until the location log has been read the first time. They belong to [filters]`.time`: a state never pairs a
 * new time filter with the features of the previous one. [logIsEmpty] tells an empty log from a range without fixes.
 */
data class MapUiState(
    val features: MapFeatures? = null,
    val filters: MapFilters = MapFilters(),
    val logIsEmpty: Boolean = false,
)

/** The location log, inside the chosen time range, as map features; follows the log, so new fixes appear while the map is open. */
class MapViewModel(
    private val repository: LocationFixRepository,
    private val activityRepository: ActivityEstimateRepository,
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {
    private val timeFilter: Flow<TimeFilter> = combine(
        savedState.getStateFlow<String?>(TIME_PRESET_KEY, null),
        savedState.getStateFlow<Long?>(CUSTOM_FIRST_KEY, null),
        savedState.getStateFlow<Long?>(CUSTOM_LAST_KEY, null),
    ) { preset, first, last -> readTimeFilter(preset, first, last) }.distinctUntilChanged()

    private val mergeStationary = savedState.getStateFlow(MERGE_STATIONARY_KEY, MapFilters().mergeStationary)

    // The window is computed each time the time filter changes or the collection starts, not every minute.
    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<MapUiState> = timeFilter.flatMapLatest { time ->
        val window = time.window(clock)
        combine(
            repository.observeBetween(window),
            activityRepository.observeBetween(window),
            mergeStationary,
            repository.observeCount(),
        ) { fixes, estimates, merge, count ->
            val trackPoints = if (merge) mergeStationaryPeriods(fixes) else fixes.map { TrackPoint.Single(it) }
            MapUiState(buildMapFeatures(trackPoints, estimates), MapFilters(time, merge), logIsEmpty = count == 0)
        }
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        MapUiState(filters = MapFilters(currentTimeFilter(), savedState[MERGE_STATIONARY_KEY] ?: MapFilters().mergeStationary)),
    )

    /** Today's date in the device zone, for the date picker. */
    fun today(): LocalDate = LocalDate.now(clock)

    fun setMergeStationary(enabled: Boolean) {
        savedState[MERGE_STATIONARY_KEY] = enabled
    }

    fun setTimeFilter(filter: TimeFilter) {
        // The dates first, so no state pairs the Custom preset with the previous dates.
        if (filter is TimeFilter.Custom) {
            savedState[CUSTOM_FIRST_KEY] = filter.first.toEpochDay()
            savedState[CUSTOM_LAST_KEY] = filter.last.toEpochDay()
        }
        savedState[TIME_PRESET_KEY] = filter.presetName()
    }

    private fun currentTimeFilter() = readTimeFilter(savedState[TIME_PRESET_KEY], savedState[CUSTOM_FIRST_KEY], savedState[CUSTOM_LAST_KEY])

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L
        private const val MERGE_STATIONARY_KEY = "mergeStationary"
        private const val TIME_PRESET_KEY = "timePreset"
        private const val CUSTOM_FIRST_KEY = "timeCustomFirstEpochDay"
        private const val CUSTOM_LAST_KEY = "timeCustomLastEpochDay"

        fun factory(
            repository: LocationFixRepository,
            activityRepository: ActivityEstimateRepository,
            clock: Clock = Clock.systemDefaultZone(),
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { MapViewModel(repository, activityRepository, createSavedStateHandle(), clock) }
            }

        private fun TimeFilter.presetName(): String = when (this) {
            TimeFilter.Today -> "TODAY"
            TimeFilter.Last24Hours -> "LAST_24_HOURS"
            TimeFilter.Last7Days -> "LAST_7_DAYS"
            TimeFilter.All -> "ALL"
            is TimeFilter.Custom -> "CUSTOM"
        }

        /** An unknown or incomplete saved choice falls back to the default. */
        private fun readTimeFilter(preset: String?, firstEpochDay: Long?, lastEpochDay: Long?): TimeFilter = when (preset) {
            "TODAY" -> TimeFilter.Today
            "LAST_7_DAYS" -> TimeFilter.Last7Days
            "ALL" -> TimeFilter.All
            "CUSTOM" -> if (firstEpochDay != null && lastEpochDay != null && firstEpochDay <= lastEpochDay) {
                TimeFilter.Custom(LocalDate.ofEpochDay(firstEpochDay), LocalDate.ofEpochDay(lastEpochDay))
            } else {
                MapFilters().time
            }
            else -> MapFilters().time
        }
    }
}
