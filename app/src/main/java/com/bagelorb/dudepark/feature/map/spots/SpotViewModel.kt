package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.StoryStep
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SpotUiState(
    /** Null until it has been read and once it is removed. */
    val spot: ParkingSpot? = null,
    /** Null while the log is analysed. */
    val story: List<StoryStep>? = null,
    val latestLoc: Loc? = null,
    val looks: Map<Transport, PinLook>,
    val developerMode: Boolean = false,
    /** Set after the spot was removed here. */
    val removal: SpotUndo? = null,
) {
    /** A pin that a trip took is history, and a possible spot was never set: only what is said to stand there can be removed. */
    val canRemove: Boolean get() = spot != null && spot.leftMillis == null && spot.source !is SpotSource.RideEnd
}

/** The details of one spot, known from [source]: why the app thinks so. */
class SpotViewModel(
    source: SpotSource,
    spots: SpotFinder,
    private val actions: SpotActions,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
) : ViewModel() {
    private data class Told(val spot: ParkingSpot?, val story: List<StoryStep>?)

    private val removal = MutableStateFlow<SpotUndo?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val told: Flow<Told> = spots.spot(source).flatMapLatest { spot ->
        if (spot == null) return@flatMapLatest flowOf(Told(null, null))
        flow {
            emit(Told(spot, null))
            emit(Told(spot, spots.story(spot)))
        }
    }

    val uiState: StateFlow<SpotUiState> = combine(told, latestLoc, settings.settings, removal) { (spot, story), loc, current, removal ->
        SpotUiState(spot, story, loc, pinLooksOf(current), current[SettingKeys.DEVELOPER_MODE], removal)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SpotUiState(looks = pinLooksOf(settings.settings.value)),
    )

    fun remove() {
        val spot = uiState.value.spot ?: return
        // A second tap finds nothing to remove any more, and must not lose how to undo the first.
        viewModelScope.launch { actions.remove(spot)?.let { removal.value = it } }
    }

    fun undoRemoval() {
        val undo = removal.value ?: return
        viewModelScope.launch {
            actions.undo(undo)
            removal.value = null
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
