package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.PinsUndo
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.SwapOption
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

data class ParkingUiState(
    /** Null until it has been read and once it is gone. */
    val parking: Parking? = null,
    val trip: TripSearch = TripSearch.Running,
    val latestLoc: Loc? = null,
    val looks: Map<Transport, PinLook>,
    val ring: RingRules,
    val swap: SwapState = SwapState(),
    /** What Home shows, without this parking and its vehicle. */
    val others: List<Parking> = emptyList(),
    /** Whether it is parked there now, as far as the app knows: of an older parking it needn't know that it ended. */
    val isParkedNow: Boolean = false,
) {
    /** A pin that a trip took is history, and the end of a ride was never set: only what is said to stand there can be moved. */
    val canMove: Boolean get() = parking != null && parking.leftMillis == null && parking.source !is ParkingSource.RideEnd

    /** Whether the [trip] is the one that the vehicle is making now. */
    val isUnderWay: Boolean get() = (trip as? TripSearch.Done)?.trip?.isUnderWay == true

    /** The way of the trip, empty while it is looked up and when there is none. */
    val way: List<GeoPoint> get() = (trip as? TripSearch.Done)?.trip?.way.orEmpty().map { it.toGeoPoint() }
}

/** What the pin can be of instead: its [options], none for a parking without a pin, and what came of choosing one. */
data class SwapState(val options: List<SwapOption> = emptyList(), val undo: PinsUndo? = null, val isTooLateToUndo: Boolean = false)

/** The search in the log for the trip that ended at a parking, or that its vehicle is making since. */
sealed interface TripSearch {
    data object Running : TripSearch

    /** The [trip], or null when the log has none. */
    data class Done(val trip: LastTrip?) : TripSearch
}

/** Whether it is the same parking, or another one of the same vehicle. */
private fun Parking.isSameAs(parking: Parking): Boolean =
    source == parking.source || (vehicle != null && vehicle.id == parking.vehicle?.id)

/** The details of one parking, known from [source]. */
class ParkingViewModel(
    private val source: ParkingSource,
    parkings: ParkingFinder,
    private val vehicles: VehicleActions,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
) : ViewModel() {
    /** What was done here, enough to take it back. */
    private data class Done(val swap: PinsUndo? = null, val isTooLateToUndo: Boolean = false)

    private val done = MutableStateFlow(Done())

    /** What was found last, and of which parking and departure: it stays in view while the log is read again. */
    private var lastFound: Pair<Any, TripSearch>? = null

    private val swapOptions: Flow<List<SwapOption>> =
        (source as? ParkingSource.Pin)?.let { vehicles.swapOptions(it.id) } ?: flowOf(emptyList())

    private val parking: Flow<Parking?> = parkings.parking(source)

    /** What the user tells about the parking, such as where it is exactly, is no reason to read the log again. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val trip: Flow<TripSearch> = parking.distinctUntilChangedBy { it?.times }.flatMapLatest { parking ->
        flow {
            emit(lastFound?.takeIf { (times, _) -> times == parking?.times }?.second ?: TripSearch.Running)
            if (parking == null) return@flow
            parkings.trip(parking).collect { trip ->
                val found = TripSearch.Done(trip)
                lastFound = parking.times to found
                emit(found)
            }
        }
    }

    /** When it came and when it left: what decides which trip there is to tell about. */
    private val Parking.times: Any get() = timeMillis to leftMillis

    private val swap = combine(swapOptions, done) { options, done -> SwapState(options, done.swap, done.isTooLateToUndo) }

    /** The parking beside what Home shows. */
    private class AmongCurrent(val parking: Parking?, val others: List<Parking>, val isParkedNow: Boolean)

    private val amongCurrent = combine(parking, parkings.current) { parking, current ->
        AmongCurrent(
            parking,
            current.parkings.filter { parking != null && !it.isSameAs(parking) },
            current.parkings.any { it.source == parking?.source && it.leftMillis == null },
        )
    }

    val uiState: StateFlow<ParkingUiState> = combine(
        amongCurrent, trip, latestLoc, settings.settings, swap,
    ) { among, trip, loc, current, swap ->
        ParkingUiState(among.parking, trip, loc, pinLooksOf(current), ringRulesOf(current), swap, among.others, among.isParkedNow)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        settings.settings.value.let { ParkingUiState(looks = pinLooksOf(it), ring = ringRulesOf(it)) },
    )

    /** The pin is of [option]. One that is no longer an option by now does nothing: the new ones are on their way. */
    fun swap(option: SwapOption) {
        val pin = source as? ParkingSource.Pin ?: return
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
