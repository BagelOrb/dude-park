package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.PinsUndo
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.spots.LastTrip
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SpotUiState(
    /** Null until it has been read and once it is removed. */
    val spot: ParkingSpot? = null,
    val trip: TripSearch = TripSearch.Running,
    val latestLoc: Loc? = null,
    val looks: Map<Transport, PinLook>,
    val ring: RingRules,
    /** Set after the spot was removed here. */
    val removal: SpotUndo? = null,
    val swap: SwapState = SwapState(),
    /** What Home shows, without this spot and its vehicle. */
    val others: List<ParkingSpot> = emptyList(),
) {
    /** A pin that a trip took is history, and the end of a ride was never set: only what is said to stand there can be removed. */
    val canRemove: Boolean get() = spot != null && spot.leftMillis == null && spot.source !is SpotSource.RideEnd

    /** Whether the [trip] is the one that the vehicle is making now. */
    val isUnderWay: Boolean get() = (trip as? TripSearch.Done)?.trip?.isUnderWay == true

    /** The way of the trip, empty while it is looked up and when there is none. */
    val way: List<GeoPoint> get() = (trip as? TripSearch.Done)?.trip?.way.orEmpty().map { it.toGeoPoint() }
}

/** What the pin can be of instead: its [options], none for a spot without a pin, and what came of choosing one. */
data class SwapState(val options: List<SwapOption> = emptyList(), val undo: PinsUndo? = null, val isTooLateToUndo: Boolean = false)

/** The search in the log for the trip that ended at a spot, or that its vehicle is making since. */
sealed interface TripSearch {
    data object Running : TripSearch

    /** The [trip], or null when the log has none. */
    data class Done(val trip: LastTrip?) : TripSearch
}

/** Whether it is the same spot, or another one of the same vehicle. */
private fun ParkingSpot.isSameAs(spot: ParkingSpot): Boolean =
    source == spot.source || (vehicle != null && vehicle.id == spot.vehicle?.id)

/** The details of one spot, known from [source]. */
class SpotViewModel(
    private val source: SpotSource,
    spots: SpotFinder,
    private val actions: SpotActions,
    private val vehicles: VehicleActions,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
) : ViewModel() {
    /** What was done here, enough to take it back. */
    private data class Done(val removal: SpotUndo? = null, val swap: PinsUndo? = null, val isTooLateToUndo: Boolean = false)

    private val done = MutableStateFlow(Done())

    /** What was found last, and of which parking and departure: it stays in view while the log is read again. */
    private var lastFound: Pair<Any, TripSearch>? = null

    private val swapOptions: Flow<List<SwapOption>> =
        (source as? SpotSource.Pin)?.let { vehicles.swapOptions(it.id) } ?: flowOf(emptyList())

    private val spot: Flow<ParkingSpot?> = spots.spot(source)

    /** What the user tells about the spot, such as where it is exactly, is no reason to read the log again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val trip: Flow<TripSearch> = spot.distinctUntilChangedBy { it?.times }.flatMapLatest { spot ->
        flow {
            emit(lastFound?.takeIf { (times, _) -> times == spot?.times }?.second ?: TripSearch.Running)
            if (spot == null) return@flow
            spots.trip(spot).collect { trip ->
                val found = TripSearch.Done(trip)
                lastFound = spot.times to found
                emit(found)
            }
        }
    }

    /** When it came and when it left: what decides which trip there is to tell about. */
    private val ParkingSpot.times: Any get() = timeMillis to leftMillis

    private val edited = combine(swapOptions, done) { options, done ->
        done.removal to SwapState(options, done.swap, done.isTooLateToUndo)
    }

    private val spotAndOthers = combine(spot, spots.current) { spot, current ->
        spot to current.spots.filter { spot != null && !it.isSameAs(spot) }
    }

    val uiState: StateFlow<SpotUiState> = combine(
        spotAndOthers, trip, latestLoc, settings.settings, edited,
    ) { (spot, others), trip, loc, current, (removal, swap) ->
        SpotUiState(spot, trip, loc, pinLooksOf(current), ringRulesOf(current), removal, swap, others)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        settings.settings.value.let { SpotUiState(looks = pinLooksOf(it), ring = ringRulesOf(it)) },
    )

    fun remove() {
        val spot = uiState.value.spot ?: return
        // A second tap finds nothing to remove any more, and must not lose how to undo the first.
        viewModelScope.launch { actions.remove(spot)?.let { undo -> done.update { it.copy(removal = undo) } } }
    }

    fun undoRemoval() {
        val undo = done.value.removal ?: return
        viewModelScope.launch {
            actions.undo(undo)
            done.update { it.copy(removal = null) }
        }
    }

    /** The pin is of [option]. One that is no longer an option by now does nothing: the new ones are on their way. */
    fun swap(option: SwapOption) {
        val pin = source as? SpotSource.Pin ?: return
        viewModelScope.launch {
            vehicles.swap(pin.id, option)?.let { undo -> done.update { it.copy(swap = undo, isTooLateToUndo = false) } }
        }
    }

    fun undoSwap() {
        val undo = done.value.swap ?: return
        viewModelScope.launch {
            val isUndone = vehicles.undo(undo)
            done.update { it.copy(swap = null, isTooLateToUndo = !isUndone) }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
