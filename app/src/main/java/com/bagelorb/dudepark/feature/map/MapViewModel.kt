package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.LocationFixRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** [features] is null until the location log has been read the first time. */
data class MapUiState(val features: MapFeatures? = null)

/** The location log as map features; follows the log, so new fixes appear while the map is open. */
class MapViewModel(repository: LocationFixRepository, activityRepository: ActivityEstimateRepository) : ViewModel() {
    val uiState: StateFlow<MapUiState> = combine(repository.observeAll(), activityRepository.observeAll()) { fixes, estimates ->
        MapUiState(buildMapFeatures(fixes, estimates))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), MapUiState())

    companion object {
        private const val STOP_TIMEOUT_MILLIS = 5_000L

        fun factory(repository: LocationFixRepository, activityRepository: ActivityEstimateRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { MapViewModel(repository, activityRepository) }
            }
    }
}
