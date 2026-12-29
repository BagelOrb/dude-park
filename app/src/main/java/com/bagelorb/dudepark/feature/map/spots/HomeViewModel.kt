package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.CurrentSpots
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.pinLooksOf
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How deep the home screen is: the answer, the other possibilities as well, or pointing the place out on the map. */
enum class HomeMode { ANSWER, OTHERS, PLACING }

data class HomeUiState(
    /** Null until the stored spots have been read. */
    val current: CurrentSpots? = null,
    /** The parked spot chosen among several, else the newest, else the one that was left. */
    val shown: ParkingSpot? = null,
    /** Where it may be instead; null while they are not looked for or not found yet. */
    val others: List<ParkingSpot>? = null,
    val latestLoc: Loc? = null,
    val mode: HomeMode = HomeMode.ANSWER,
    val looks: Map<Transport, PinLook>,
) {
    val answers: List<ParkingSpot> get() = current?.let { it.parked + listOfNotNull(it.left) }.orEmpty()
}

/** How a correction ended, for the snackbar; [undo] is null when nothing could be changed. */
data class SpotEdit(val undo: SpotUndo?)

/**
 * The home screen: where it is parked, and one step deeper where it may be instead. The other spots are looked for only while they are
 * listed, as that analyses the log.
 */
class HomeViewModel(
    private val spots: SpotFinder,
    private val actions: SpotActions,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
    private val clock: Clock,
) : ViewModel() {
    private val mode = MutableStateFlow(HomeMode.ANSWER)
    private val chosen = MutableStateFlow<SpotSource?>(null)
    private val edits = MutableSharedFlow<SpotEdit>(extraBufferCapacity = 8)

    /** How each correction ended. */
    val outcomes: SharedFlow<SpotEdit> = edits.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val others: Flow<List<ParkingSpot>?> = mode.map { it == HomeMode.OTHERS }.distinctUntilChanged().flatMapLatest { listed ->
        if (!listed) return@flatMapLatest flowOf(null)
        spots.current.flatMapLatest { current ->
            flow {
                emit(null)
                emitAll(spots.others(shown = current.parked + listOfNotNull(current.left)))
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(spots.current, chosen, ::Pair), others, latestLoc, mode, settings.settings.map(::pinLooksOf),
    ) { (current, chosen), others, loc, mode, looks ->
        val shown = current.parked.firstOrNull { it.source == chosen } ?: current.parked.firstOrNull() ?: current.left
        HomeUiState(current, shown, others, loc, mode, looks)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HomeUiState(looks = pinLooksOf(settings.settings.value)),
    )

    /** Shows another one of the parked spots. */
    fun choose(spot: ParkingSpot) {
        chosen.value = spot.source
    }

    fun setMode(mode: HomeMode) {
        this.mode.value = mode
    }

    /** "It was here": what is shown stands at [spot] instead. */
    fun correctTo(spot: ParkingSpot) = correct(spot) { vehicle -> actions.confirm(vehicle, spot) }

    /** The user pointed out where it is parked now. */
    fun placeAt(place: Place) = correct { vehicle -> actions.parkedAt(vehicle, place, clock.millis()) }

    private fun correct(spot: ParkingSpot? = null, edit: suspend (Vehicle) -> SpotUndo?) {
        val shown = uiState.value.shown
        // Without anything to go by it is most likely a car.
        val vehicle = shown?.vehicle ?: spot?.vehicle ?: Vehicle(0, spot?.transport ?: Transport.VEHICLE, clock.millis())
        mode.value = HomeMode.ANSWER
        viewModelScope.launch {
            val undo = edit(vehicle)
            undo?.placedPin?.let { chosen.value = SpotSource.Pin(it) }
            edits.emit(SpotEdit(undo))
        }
    }

    fun undo(undo: SpotUndo) {
        viewModelScope.launch { if (!actions.undo(undo)) edits.emit(SpotEdit(null)) }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
