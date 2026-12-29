package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.SavedStateHandle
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
import com.bagelorb.dudepark.domain.pins.SwapOption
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
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** How deep the home screen is: the answer, all about it, or changing the location of what is shown. */
enum class HomeMode {
    ANSWER,
    DETAILS,
    CHANGE_LOCATION,
}

/** What the home screen can be about: where something is parked or was left, or a tracked vehicle [without a place][NoPlace]. */
sealed interface HomeAnswer {
    val vehicle: Vehicle?

    data class At(val spot: ParkingSpot) : HomeAnswer {
        override val vehicle get() = spot.vehicle
    }

    data class NoPlace(override val vehicle: Vehicle) : HomeAnswer
}

/** A tracked vehicle stays the same answer wherever it goes. */
internal val HomeAnswer.key: Any
    get() = vehicle?.takeIf { it.isTracked }?.id ?: when (this) {
        is HomeAnswer.At -> spot.source
        is HomeAnswer.NoPlace -> vehicle
    }

data class HomeUiState(
    /** Null until the stored spots have been read. */
    val current: CurrentSpots? = null,
    /** The one chosen among the [answers], else the first. */
    val shown: HomeAnswer? = null,
    /** The detected places where it may be instead; null while they are not looked for or not found yet. */
    val others: List<ParkingSpot>? = null,
    val latestLoc: Loc? = null,
    val mode: HomeMode = HomeMode.ANSWER,
    val looks: Map<Transport, PinLook>,
    /** Whether to ask if guesses can go, now that the user has said something about a vehicle. */
    val asksToHideGuesses: Boolean = false,
    /** Where back and *Cancel* lead from *Change location*. */
    val back: HomeMode = HomeMode.ANSWER,
    /** The one of the [others] that was chosen in *Change location*, or null for the point under the pin. */
    val picked: ParkingSpot? = null,
) {
    /** Whether the mode makes sense only for the spot it was opened for. */
    val isAboutShown: Boolean get() = isAboutShown(mode, back)

    /** What is parked, what has left and what has no place yet, and then the guesses. */
    val answers: List<HomeAnswer>
        get() = current?.answers.orEmpty()
    val shownSpot: ParkingSpot? get() = (shown as? HomeAnswer.At)?.spot
}

private fun isAboutShown(mode: HomeMode, back: HomeMode): Boolean =
    mode == HomeMode.DETAILS || (mode == HomeMode.CHANGE_LOCATION && back == HomeMode.DETAILS)

internal val CurrentSpots.spots: List<ParkingSpot> get() = parked + left + guesses

private val CurrentSpots.answers: List<HomeAnswer>
    get() = (parked + left).map(HomeAnswer::At) + unplaced.map(HomeAnswer::NoPlace) + guesses.map(HomeAnswer::At)

internal val HomeAnswer.source: SpotSource? get() = (this as? HomeAnswer.At)?.spot?.source

/**
 * The answer the user chose: the one with this [key], wherever it goes, or else what is now at [source], as that can be of another
 * vehicle. Without a key it is the spot that counts, while its vehicle changes.
 */
private data class Chosen(val key: Any?, val source: SpotSource? = null) {
    constructor(answer: HomeAnswer) : this(answer.key, answer.source)

    fun among(answers: List<HomeAnswer>): HomeAnswer? =
        answers.firstOrNull { it.key == key } ?: source?.let { source -> answers.firstOrNull { it.source == source } }
}

private fun shownOf(answers: List<HomeAnswer>, chosen: Chosen?): HomeAnswer? = chosen?.among(answers) ?: answers.firstOrNull()

/** How a correction ended, for the snackbar; [undo] is null when nothing could be changed. */
data class SpotEdit(val undo: SpotUndo?, val kind: Kind = Kind.PLACED) {
    enum class Kind { PLACED, REMOVED, SWAPPED }
}

/**
 * The home screen: where it is parked, and one step deeper changing that. The other places are detected only while the location is changed,
 * as that analyses the log.
 */
class HomeViewModel(
    private val spots: SpotFinder,
    private val actions: SpotActions,
    private val vehicles: VehicleActions,
    latestLoc: Flow<Loc?>,
    private val settings: SettingsAccess,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val chosen = MutableStateFlow(savedSource()?.let { Chosen(null, it) })
    private val mode = MutableStateFlow(if (chosen.value == null) HomeMode.ANSWER else HomeMode.DETAILS)

    private val change = MutableStateFlow(LocationChange())

    /** The ids of the vehicles that were first tracked here, until the question about guesses is answered. */
    private val newVehicles = MutableStateFlow(emptySet<Long>())
    private val edits = MutableSharedFlow<SpotEdit>(extraBufferCapacity = 8)

    /** How each correction ended. */
    val outcomes: SharedFlow<SpotEdit> = edits.asSharedFlow()

    private val isChanging = mode.map { it == HomeMode.CHANGE_LOCATION }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val others: Flow<List<ParkingSpot>?> = isChanging.flatMapLatest { asked ->
        if (!asked) return@flatMapLatest flowOf(null)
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
        combine(spots.current, chosen, ::Pair), others, latestLoc, combine(mode, change, ::Pair),
        combine(settings.settings, newVehicles, ::Pair),
    ) { (current, chosen), others, loc, (mode, change), (now, newVehicles) ->
        val asks = newVehicles.isNotEmpty() && now[SettingKeys.PINS_SHOW_GUESSES] && now[SettingKeys.PINS_ASK_ABOUT_GUESSES]
        // One that is not detected any more can't be set.
        val picked = change.picked?.takeIf { picked -> others == null || others.any { it.source == picked.source } }
        val state = HomeUiState(current, shown = null, others, loc, mode, pinLooksOf(now), back = change.back, picked = picked)
        // What was chosen can be gone, and the details of something else are not what the user opened.
        val isOpen = chosen?.among(state.answers) is HomeAnswer.At
        val shownMode = if (isOpen || !isAboutShown(mode, change.back)) mode else HomeMode.ANSWER
        state.copy(shown = shownOf(state.answers, chosen), mode = shownMode, asksToHideGuesses = asks && shownMode == HomeMode.ANSWER)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), HomeUiState(looks = pinLooksOf(settings.settings.value)),
    )

    init {
        viewModelScope.launch {
            var known: Set<Long>? = null
            // However it came to be tracked: added here, or by saying something about a guess.
            spots.current.map { it.answers }.distinctUntilChangedBy { trackedIdsOf(it) }.collect { answers ->
                val now = trackedIdsOf(answers)
                val new = known?.let { now - it }.orEmpty()
                val isOpen = mode.value != HomeMode.ANSWER && chosen.value?.among(answers) != null
                if (new.isNotEmpty() && !isOpen) chosen.value = Chosen(new.last())
                // One taken back or removed is nothing to ask about any more.
                newVehicles.value = (newVehicles.value + new).intersect(now)
                known = now
            }
        }
        viewModelScope.launch {
            followVehicle()
            // A guess that has become a vehicle is followed as that from here on.
            spots.current.collect { current ->
                val chosenNow = chosen.value?.takeIf { it.key != null } ?: return@collect
                if (current.answers.none { it.key == chosenNow.key }) chosenNow.among(current.answers)?.let { chosen.value = Chosen(it) }
            }
        }
        viewModelScope.launch {
            // Its spot can go meanwhile, as by the Undo that is still offered: then it is over, also when a spot comes back later.
            combine(spots.current, chosen, mode, change) { current, chosen, mode, change ->
                mode == HomeMode.CHANGE_LOCATION && isAboutShown(mode, change.back) && chosen?.among(current.answers) !is HomeAnswer.At
            }.collect { isOver -> if (isOver) mode.value = HomeMode.ANSWER }
        }
        viewModelScope.launch {
            combine(mode, change, chosen) { mode, change, chosen -> chosen?.source.takeIf { isAboutShown(mode, change.back) } }
                .collect(::save)
        }
    }

    /** After its vehicle has changed, what is at the chosen spot is followed again wherever it goes. */
    private suspend fun followVehicle() {
        val spot = chosen.value?.takeIf { it.key == null } ?: return
        val answer = spot.among(spots.current.first().answers) ?: return
        chosen.compareAndSet(spot, Chosen(answer))
    }

    private fun trackedIdsOf(answers: List<HomeAnswer>): Set<Long> =
        answers.mapNotNull { it.vehicle }.filter { it.isTracked }.map { it.id }.toSet()

    /** Whose details were open when Android ended the app, as it may while the camera app takes a photo for them. */
    private fun savedSource(): SpotSource? =
        saved.get<Long>(OPEN_PIN)?.let(SpotSource::Pin) ?: saved.get<Long>(OPEN_MARK)?.let(SpotSource::Mark)

    private fun save(open: SpotSource?) {
        saved[OPEN_PIN] = (open as? SpotSource.Pin)?.id
        saved[OPEN_MARK] = (open as? SpotSource.Mark)?.id
    }

    /** The answer to whether to hide guesses. */
    fun answerHideGuesses(hides: Boolean, asksAgain: Boolean) {
        newVehicles.value = emptySet()
        if (hides) settings.set(SettingKeys.PINS_SHOW_GUESSES, false)
        if (!asksAgain) settings.set(SettingKeys.PINS_ASK_ABOUT_GUESSES, false)
    }

    fun remove(vehicle: Vehicle) {
        viewModelScope.launch { vehicles.remove(vehicle.id) }
    }

    /** Shows all about another one of the answers, unless there is nothing to tell as it has no place. */
    fun choose(answer: HomeAnswer) {
        chosen.value = Chosen(answer)
        mode.value = if (answer is HomeAnswer.At) HomeMode.DETAILS else HomeMode.ANSWER
    }

    fun setMode(mode: HomeMode) {
        // The details and the changes stay those of what is shown now, also when a newer one comes in.
        if (mode != HomeMode.ANSWER) uiState.value.shown?.let { chosen.value = Chosen(it) }
        val from = uiState.value.mode
        if (mode == HomeMode.CHANGE_LOCATION && from != mode) change.value = LocationChange(back = from)
        this.mode.value = mode
    }

    /** The detected place that *Set* will take; null for the point under the pin. */
    fun pick(spot: ParkingSpot?) = change.update { it.copy(picked = spot) }

    /** What is shown stands at [spot] instead. */
    fun correctTo(spot: ParkingSpot) = correct(spot) { vehicle -> actions.confirm(vehicle, spot) }

    /** Nothing is parked at the shown spot. */
    fun removeSpot() {
        val spot = uiState.value.shownSpot ?: return
        mode.value = HomeMode.ANSWER
        viewModelScope.launch { actions.remove(spot)?.let { edits.emit(SpotEdit(it, SpotEdit.Kind.REMOVED)) } }
    }

    /** The shown pin is of [option]. One that is no longer an option by now does nothing: the new ones are on their way. */
    fun swap(option: SwapOption) {
        val pin = uiState.value.shownSpot?.source as? SpotSource.Pin ?: return
        val before = chosen.value
        chosen.value = Chosen(null, pin)
        viewModelScope.launch {
            val undo = vehicles.swap(pin.id, option)
            // The pin itself goes when the other one is under way: then it is still about the vehicle.
            if (undo == null || undo.after.none { it.id == pin.id && it.removal == null }) chosen.value = before
            followVehicle()
            if (undo != null) edits.emit(SpotEdit(SpotUndo(undo), SpotEdit.Kind.SWAPPED))
        }
    }

    /** The user pointed out where it is parked now. */
    fun placeAt(place: Place) = correct { vehicle -> actions.parkedAt(vehicle, place, clock.millis()) }

    private fun correct(spot: ParkingSpot? = null, edit: suspend (Vehicle) -> SpotUndo?) {
        val state = uiState.value
        // A parking mark doesn't tell what stands there, but with one vehicle that it can be it is that.
        val only = state.answers.mapNotNull { it.vehicle }.filter { it.isTracked && it.transport == (spot?.transport ?: it.transport) }
            .singleOrNull()?.takeIf { state.shownSpot?.source is SpotSource.Mark }
        // Without anything to go by it is most likely a car.
        val vehicle = state.shown?.vehicle ?: only ?: spot?.vehicle ?: Vehicle(0, spot?.transport ?: Transport.VEHICLE, clock.millis())
        mode.value = HomeMode.ANSWER
        viewModelScope.launch {
            val undo = edit(vehicle)
            undo?.placed?.after?.last()?.vehicle?.let { chosen.value = Chosen(it.id) }
            edits.emit(SpotEdit(undo))
        }
    }

    fun undo(edit: SpotEdit) {
        val undo = edit.undo ?: return
        val before = chosen.value
        // Back to the spot whose vehicle was changed. Any other correction is about the vehicle, and what is shown may be gone now.
        if (edit.kind == SpotEdit.Kind.SWAPPED) chosen.update { if (it?.source == null) it else it.copy(key = null) }
        viewModelScope.launch {
            val isUndone = actions.undo(undo)
            followVehicle()
            if (chosen.value?.key == null) chosen.value = before
            if (!isUndone) edits.emit(SpotEdit(null))
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val OPEN_PIN = "openPin"
        const val OPEN_MARK = "openMark"
    }
}
