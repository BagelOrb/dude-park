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
import com.bagelorb.dudepark.domain.spots.LastTrip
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SpotUiState(
    /** Null until it has been read and once it is removed. */
    val spot: ParkingSpot? = null,
    /** Null while the log is analysed. */
    val story: List<StoryStep>? = null,
    val trip: TripSearch = TripSearch.Running,
    val latestLoc: Loc? = null,
    val looks: Map<Transport, PinLook>,
    val developerMode: Boolean = false,
    /** Set after the spot was removed here. */
    val removal: SpotUndo? = null,
) {
    /** A pin that a trip took is history, and a possible spot was never set: only what is said to stand there can be removed. */
    val canRemove: Boolean get() = spot != null && spot.leftMillis == null && spot.source !is SpotSource.RideEnd
}

/** The search in the log for the trip that ended at a spot. */
sealed interface TripSearch {
    data object Running : TripSearch

    /** The [trip], or null when the log has none. */
    data class Done(val trip: LastTrip?) : TripSearch
}

/** The details of one spot, known from [source]: why the app thinks so. */
class SpotViewModel(
    source: SpotSource,
    spots: SpotFinder,
    private val actions: SpotActions,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
) : ViewModel() {
    /** What the log tells about the spot. */
    private data class Told(val story: List<StoryStep>? = null, val trip: TripSearch = TripSearch.Running)

    private val removal = MutableStateFlow<SpotUndo?>(null)

    private val spot: Flow<ParkingSpot?> = spots.spot(source)

    /** Another name or look of the vehicle is no reason to read the log again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val told: Flow<Told> = spot.map { it?.copy(vehicle = null) }.distinctUntilChanged().flatMapLatest { spot ->
        flow {
            emit(Told())
            if (spot == null) return@flow
            val story = spots.story(spot)
            emit(Told(story))
            emit(Told(story, TripSearch.Done(spots.lastTrip(spot))))
        }
    }

    val uiState: StateFlow<SpotUiState> = combine(spot, told, latestLoc, settings.settings, removal) { spot, told, loc, current, removal ->
        SpotUiState(spot, told.story, told.trip, loc, pinLooksOf(current), current[SettingKeys.DEVELOPER_MODE], removal)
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
