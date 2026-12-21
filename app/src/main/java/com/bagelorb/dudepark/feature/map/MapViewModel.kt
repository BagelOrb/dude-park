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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The filters of explore mode. */
data class MapFilters(
    /** Merge periods of standing still into one point (`mergeStationaryPeriods`). */
    val mergeStationary: Boolean = true,
)

/** [features] is null until the location log has been read the first time. */
data class MapUiState(val features: MapFeatures? = null, val filters: MapFilters = MapFilters())

/** The location log as map features; follows the log, so new fixes appear while the map is open. */
class MapViewModel(
    repository: LocationFixRepository,
    activityRepository: ActivityEstimateRepository,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val filters = savedState.getStateFlow(MERGE_STATIONARY_KEY, MapFilters().mergeStationary).map { MapFilters(it) }

    val uiState: StateFlow<MapUiState> = combine(repository.observeAll(), activityRepository.observeAll(), filters) { fixes, estimates, filters ->
        val trackPoints = if (filters.mergeStationary) mergeStationaryPeriods(fixes) else fixes.map { TrackPoint.Single(it) }
        MapUiState(buildMapFeatures(trackPoints, estimates), filters)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        MapUiState(filters = MapFilters(savedState[MERGE_STATIONARY_KEY] ?: MapFilters().mergeStationary)),
    )

    fun setMergeStationary(enabled: Boolean) {
        savedState[MERGE_STATIONARY_KEY] = enabled
    }

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L
        private const val MERGE_STATIONARY_KEY = "mergeStationary"

        fun factory(repository: LocationFixRepository, activityRepository: ActivityEstimateRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { MapViewModel(repository, activityRepository, createSavedStateHandle()) }
            }
    }
}
