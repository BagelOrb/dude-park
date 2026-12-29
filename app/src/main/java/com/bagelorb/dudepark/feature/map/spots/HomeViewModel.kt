package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.CurrentSpots
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.isGuess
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

/** What the home screen can be about: where something is parked or was left, or one of the user's vehicles [without a place][NoPlace]. */
sealed interface HomeAnswer {
    val vehicle: Vehicle?

    data class At(val spot: ParkingSpot) : HomeAnswer {
        override val vehicle get() = spot.vehicle
    }

    data class NoPlace(override val vehicle: Vehicle) : HomeAnswer
}

/** One of the user's vehicles stays the same answer wherever it goes. */
internal val HomeAnswer.key: Any
    get() = vehicle?.takeIf { it.isOwn }?.id ?: when (this) {
        is HomeAnswer.At -> spot.source
        is HomeAnswer.NoPlace -> vehicle
    }

data class HomeUiState(
    /** Null until the stored spots have been read. */
    val current: CurrentSpots? = null,
    /** The one chosen among the [answers], else the first. */
    val shown: HomeAnswer? = null,
    /** Where it may be instead; null while they are not looked for or not found yet. */
    val others: List<ParkingSpot>? = null,
    val latestLoc: Loc? = null,
    val mode: HomeMode = HomeMode.ANSWER,
    val looks: Map<Transport, PinLook>,
    /** Whether to ask if guesses can go, now that the user has said something about a vehicle of their own. */
    val asksOnlyOwn: Boolean = false,
) {
    /** What is parked, what has left and what has no place yet, and then the guesses. */
    val answers: List<HomeAnswer>
        get() = current?.answers.orEmpty()
    val shownSpot: ParkingSpot? get() = (shown as? HomeAnswer.At)?.spot
}

internal val CurrentSpots.spots: List<ParkingSpot> get() = parked + left + guesses

private val CurrentSpots.answers: List<HomeAnswer>
    get() = (parked + left).map(HomeAnswer::At) + unplaced.map(HomeAnswer::NoPlace) + guesses.map(HomeAnswer::At)

private fun shownOf(answers: List<HomeAnswer>, chosen: Any?): HomeAnswer? =
    answers.firstOrNull { it.key == chosen } ?: answers.firstOrNull()

/** How a correction ended, for the snackbar; [undo] is null when nothing could be changed. */
data class SpotEdit(val undo: SpotUndo?)

/**
 * The home screen: where it is parked, and one step deeper where it may be instead. The other spots are looked for only while they are
 * listed, as that analyses the log.
 */
class HomeViewModel(
    private val spots: SpotFinder,
    private val actions: SpotActions,
    private val vehicles: VehicleActions,
    latestLoc: Flow<Loc?>,
    private val settings: SettingsAccess,
    private val clock: Clock,
) : ViewModel() {
    private val mode = MutableStateFlow(HomeMode.ANSWER)
    private val chosen = MutableStateFlow<Any?>(null)

    /** The ids of the vehicles that became the user's own here, until the question about guesses is answered. */
    private val newVehicles = MutableStateFlow(emptySet<Long>())
    private val edits = MutableSharedFlow<SpotEdit>(extraBufferCapacity = 8)

    /** How each correction ended. */
    val outcomes: SharedFlow<SpotEdit> = edits.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val others: Flow<List<ParkingSpot>?> = mode.map { it == HomeMode.OTHERS }.distinctUntilChanged().flatMapLatest { listed ->
        if (!listed) return@flatMapLatest flowOf(null)
        combine(spots.current, chosen) { current, chosen ->
            // A guess on Home can be where the shown vehicle is.
            val shown = shownOf(current.answers, chosen)
            current.answers.filterIsInstance<HomeAnswer.At>().filter { it == shown || !it.spot.isGuess }.map { it.spot }
        }.distinctUntilChanged().flatMapLatest { taken ->
            flow {
                emit(null)
                emitAll(spots.others(shown = taken))
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(spots.current, chosen, ::Pair), others, latestLoc, mode, combine(settings.settings, newVehicles, ::Pair),
    ) { (current, chosen), others, loc, mode, (now, newVehicles) ->
        val asks = newVehicles.isNotEmpty() && now[SettingKeys.PINS_SHOW_GUESSES] && now[SettingKeys.PINS_ASK_ONLY_OWN]
        val state = HomeUiState(current, shown = null, others, loc, mode, pinLooksOf(now), asks)
        state.copy(shown = shownOf(state.answers, chosen))
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HomeUiState(looks = pinLooksOf(settings.settings.value)),
    )

    init {
        viewModelScope.launch {
            var known: Set<Long>? = null
            // However the user made it their own: added here, or by saying something about a guess.
            spots.current.map { current -> current.answers.mapNotNull { it.vehicle }.filter { it.isOwn }.map { it.id }.toSet() }
                .distinctUntilChanged().collect { now ->
                    val new = known?.let { now - it }.orEmpty()
                    if (new.isNotEmpty()) chosen.value = new.last()
                    // One taken back or removed is nothing to ask about any more.
                    newVehicles.value = (newVehicles.value + new).intersect(now)
                    known = now
                }
        }
    }

    /** The answer to whether to show only the user's own vehicles. */
    fun showOnlyOwn(isOnlyOwn: Boolean, asksAgain: Boolean) {
        newVehicles.value = emptySet()
        if (isOnlyOwn) settings.set(SettingKeys.PINS_SHOW_GUESSES, false)
        if (!asksAgain) settings.set(SettingKeys.PINS_ASK_ONLY_OWN, false)
    }

    fun remove(vehicle: Vehicle) {
        viewModelScope.launch { vehicles.remove(vehicle.id) }
    }

    /** Shows another one of the answers. */
    fun choose(answer: HomeAnswer) {
        chosen.value = answer.key
    }

    fun setMode(mode: HomeMode) {
        this.mode.value = mode
    }

    /** "It was here": what is shown stands at [spot] instead. */
    fun correctTo(spot: ParkingSpot) = correct(spot) { vehicle -> actions.confirm(vehicle, spot) }

    /** The user pointed out where it is parked now. */
    fun placeAt(place: Place) = correct { vehicle -> actions.parkedAt(vehicle, place, clock.millis()) }

    private fun correct(spot: ParkingSpot? = null, edit: suspend (Vehicle) -> SpotUndo?) {
        val state = uiState.value
        // A parking mark doesn't tell what stands there, but with one vehicle that it can be it is that.
        val only = state.answers.mapNotNull { it.vehicle }.filter { it.isOwn && it.transport == (spot?.transport ?: it.transport) }
            .singleOrNull()?.takeIf { state.shownSpot?.source is SpotSource.Mark }
        // Without anything to go by it is most likely a car.
        val vehicle = state.shown?.vehicle ?: only ?: spot?.vehicle ?: Vehicle(0, spot?.transport ?: Transport.VEHICLE, clock.millis())
        mode.value = HomeMode.ANSWER
        viewModelScope.launch {
            val undo = edit(vehicle)
            undo?.placed?.after?.last()?.vehicle?.let { chosen.value = it.id }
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
