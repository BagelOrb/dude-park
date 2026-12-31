package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.ParkingActions
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.parkings.ParkingUndo
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.CurrentParkings
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.parkings.isGuess
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.feature.map.pinLooksOf
import java.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How deep the home screen is: the answer, all about it, or changing the location of what is shown. */
enum class HomeMode {
    ANSWER,
    DETAILS,
    CHANGE_LOCATION,
}

/** A tracked vehicle stays the same answer wherever it goes. */
internal val Parking.key: Any
    get() = vehicle?.takeIf { it.isTracked }?.id ?: source

data class HomeUiState(
    /** Null until the stored parkings have been read. */
    val current: CurrentParkings? = null,
    /** The one chosen among the [answers], else the first. */
    val shown: Parking? = null,
    /** The detected places where it may be instead; null while they are not looked for or not found yet. */
    val others: List<Parking>? = null,
    val latestLoc: Loc? = null,
    val mode: HomeMode = HomeMode.ANSWER,
    val looks: Map<Transport, PinLook>,
    val ring: RingRules,
    /** Whether to ask if guesses can go, now that the user has said something about a vehicle. */
    val asksToHideGuesses: Boolean = false,
    /** Where back and *Cancel* lead from *Change location*. */
    val back: HomeMode = HomeMode.ANSWER,
    /** The one of the [others] that was chosen in *Change location*, or null for the point under the pin. */
    val picked: Parking? = null,
) {
    /** Whether the mode makes sense only for the parking it was opened for. */
    val isAboutShown: Boolean get() = isAboutShown(mode, back)

    /** What is parked and what has left, and then the guesses. */
    val answers: List<Parking> get() = current?.parkings.orEmpty()

    /**
     * The [answers] as they are listed to choose from: the tracked vehicles in the order in which they were added, so that the newest is
     * the last, and before them what isn't one of those.
     */
    val listed: List<Parking>
        get() = answers.partition { it.vehicle?.isTracked == true }.let { (tracked, others) ->
            others + tracked.sortedWith(compareBy({ it.vehicle?.createdMillis }, { it.vehicle?.id }))
        }
}

private fun isAboutShown(mode: HomeMode, back: HomeMode): Boolean =
    mode == HomeMode.DETAILS || (mode == HomeMode.CHANGE_LOCATION && back == HomeMode.DETAILS)

internal val CurrentParkings.parkings: List<Parking> get() = parked + left + guesses

/**
 * The answer the user chose: the one with this [key], wherever it goes, or else what is now at [source], as that can be of another
 * vehicle. Without a key it is the parking that counts, while its vehicle changes.
 */
private data class Chosen(val key: Any?, val source: ParkingSource? = null) {
    constructor(answer: Parking) : this(answer.key, answer.source)

    fun among(answers: List<Parking>): Parking? =
        answers.firstOrNull { it.key == key } ?: source?.let { source -> answers.firstOrNull { it.source == source } }
}

private fun shownOf(answers: List<Parking>, chosen: Chosen?): Parking? = chosen?.among(answers) ?: answers.firstOrNull()

/** How a correction ended, for the snackbar; [undo] is null when nothing could be changed. */
data class ParkingEdit(
    val undo: ParkingUndo?,
    val kind: Kind = Kind.PLACED,
    /** Whether what is shown stays the vehicle, also after a swap or its undoing, instead of the parking. */
    val isAboutVehicle: Boolean = kind != Kind.SWAPPED,
) {
    enum class Kind { PLACED, SWAPPED, REMOVED, ASSIGNED }
}

/**
 * The home screen: where it is parked, and one step deeper changing that. The other places are detected only while the location is changed,
 * as that analyses the log.
 */
class HomeViewModel(
    private val parkings: ParkingFinder,
    private val actions: ParkingActions,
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

    /** The vehicle whose removal is being undone, which is no new one. */
    private var broughtBack: Long? = null
    private val edits = MutableSharedFlow<ParkingEdit>(extraBufferCapacity = 8)

    /** How each correction ended. */
    val outcomes: SharedFlow<ParkingEdit> = edits.asSharedFlow()

    private val isChanging = mode.map { it == HomeMode.CHANGE_LOCATION }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val others: Flow<List<Parking>?> = isChanging.flatMapLatest { asked ->
        if (!asked) return@flatMapLatest flowOf(null)
        combine(parkings.current, chosen) { current, chosen ->
            // A guess on Home can be where the shown vehicle is.
            val shown = shownOf(current.parkings, chosen)
            shown to current.parkings.filter { it != shown && !it.isGuess }
        }.distinctUntilChanged().flatMapLatest { (shown, known) ->
            flow {
                emit(null)
                emitAll(parkings.others(shown, known))
            }
        }
    }

    val uiState: StateFlow<HomeUiState> = combine(
        combine(parkings.current, chosen, ::Pair), others, latestLoc, combine(mode, change, ::Pair),
        combine(settings.settings, newVehicles, ::Pair),
    ) { (current, chosen), others, loc, (mode, change), (now, newVehicles) ->
        val asks = newVehicles.isNotEmpty() && now[SettingKeys.PINS_SHOW_GUESSES] && now[SettingKeys.PINS_ASK_ABOUT_GUESSES]
        // One that is not detected any more can't be set.
        val picked = change.picked?.takeIf { picked -> others == null || others.any { it.source == picked.source } }
        val state = HomeUiState(
            current, shown = null, others, loc, mode, pinLooksOf(now), ringRulesOf(now), back = change.back, picked = picked,
        )
        // What was chosen can be gone, and the details of something else are not what the user opened.
        val isOpen = chosen?.among(state.answers) != null
        val shownMode = if (isOpen || !isAboutShown(mode, change.back)) mode else HomeMode.ANSWER
        state.copy(shown = shownOf(state.answers, chosen), mode = shownMode, asksToHideGuesses = asks && shownMode == HomeMode.ANSWER)
    }.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        settings.settings.value.let { HomeUiState(looks = pinLooksOf(it), ring = ringRulesOf(it)) },
    )

    init {
        viewModelScope.launch {
            var known: Set<Long>? = null
            // However it came to be tracked: added here, or by saying something about a guess.
            vehicles.tracked.map { all -> all.map { it.id }.toSet() }.distinctUntilChanged().collect { now ->
                val new = known?.let { now - it }.orEmpty()
                val isOpen = mode.value != HomeMode.ANSWER && chosen.value?.among(parkings.current.first().parkings) != null
                if (new.isNotEmpty() && !isOpen) chosen.value = Chosen(new.last())
                // One taken back or removed is nothing to ask about any more.
                newVehicles.value = (newVehicles.value + new - setOfNotNull(broughtBack)).intersect(now)
                known = now
            }
        }
        viewModelScope.launch {
            followVehicle()
            // A guess that has become a vehicle is followed as that from here on, and a vehicle to the parking where it is.
            parkings.current.collect { current ->
                val chosenNow = chosen.value?.takeIf { it.key != null } ?: return@collect
                chosenNow.among(current.parkings)?.let { chosen.compareAndSet(chosenNow, Chosen(it)) }
            }
        }
        viewModelScope.launch {
            // Its parking can go meanwhile, as by the Undo that is still offered: then it is over, also when a parking comes back later.
            combine(parkings.current, chosen, mode, change) { current, chosen, mode, change ->
                mode == HomeMode.CHANGE_LOCATION && isAboutShown(mode, change.back) && chosen?.among(current.parkings) == null
            }.collect { isOver -> if (isOver) mode.value = HomeMode.ANSWER }
        }
        viewModelScope.launch {
            combine(mode, change, chosen) { mode, change, chosen -> chosen?.source.takeIf { isAboutShown(mode, change.back) } }
                .collect(::save)
        }
    }

    /** After its vehicle has changed, what is at the chosen parking is followed again wherever it goes. */
    private suspend fun followVehicle() {
        val parking = chosen.value?.takeIf { it.key == null } ?: return
        val answer = parking.among(parkings.current.first().parkings) ?: return
        chosen.compareAndSet(parking, Chosen(answer))
    }

    /** Whose details were open when Android ended the app, as it may while the camera app takes a photo for them. */
    private fun savedSource(): ParkingSource? =
        saved.get<Long>(OPEN_PIN)?.let(ParkingSource::Pin) ?: saved.get<Long>(OPEN_MARK)?.let(ParkingSource::Mark)

    private fun save(open: ParkingSource?) {
        saved[OPEN_PIN] = (open as? ParkingSource.Pin)?.id
        saved[OPEN_MARK] = (open as? ParkingSource.Mark)?.id
    }

    /** The answer to whether to hide guesses. */
    fun answerHideGuesses(hides: Boolean, asksAgain: Boolean) {
        newVehicles.value = emptySet()
        if (hides) settings.set(SettingKeys.PINS_SHOW_GUESSES, false)
        if (!asksAgain) settings.set(SettingKeys.PINS_ASK_ABOUT_GUESSES, false)
    }

    /** Shows all about another one of the answers. */
    fun choose(answer: Parking) {
        chosen.value = Chosen(answer)
        mode.value = HomeMode.DETAILS
    }

    /** Shows the parking that a notification was about; one that is gone by now leaves the answer. */
    fun open(request: OpenParking) {
        val asked = Chosen(null, ParkingSource.Pin(request.pinId))
        chosen.value = asked
        change.value = LocationChange(back = HomeMode.DETAILS)
        mode.value = if (request.changesLocation) HomeMode.CHANGE_LOCATION else HomeMode.DETAILS
        viewModelScope.launch {
            // Nor does one that gets its id later open by itself, as a restore can bring.
            val isGone = asked.among(parkings.current.first().parkings) == null
            if (isGone && chosen.compareAndSet(asked, null)) mode.value = HomeMode.ANSWER else followVehicle()
        }
    }

    fun setMode(mode: HomeMode) {
        // The details and the changes stay those of what is shown now, also when a newer one comes in.
        if (mode != HomeMode.ANSWER) uiState.value.shown?.let { chosen.value = Chosen(it) }
        val from = uiState.value.mode
        if (mode == HomeMode.CHANGE_LOCATION && from != mode) change.value = LocationChange(back = from)
        this.mode.value = mode
    }

    /** The detected place that *Set* will take; null for the point under the pin. */
    fun pick(parking: Parking?) = change.update { it.copy(picked = parking) }

    /** What is shown stands at [parking] instead. */
    fun correctTo(parking: Parking) = correct(parking) { vehicle -> actions.confirm(vehicle, parking) }

    /**
     * The shown pin is of [option]. One that is no longer an option by now does nothing: the new ones are on their way. Afterwards it is
     * still about the pin, but about the vehicle where that was to go elsewhere: in *Change location*, which ends with this.
     */
    fun swap(option: SwapOption) {
        val state = uiState.value
        val pin = state.shown?.source as? ParkingSource.Pin ?: return
        // In the answer nothing may have been chosen yet.
        val before = chosen.value ?: Chosen(state.shown)
        val isChanging = state.mode == HomeMode.CHANGE_LOCATION
        if (isChanging) mode.value = state.back
        val isAboutVehicle = isChanging && state.shown.vehicle?.isTracked == true
        if (!isAboutVehicle) chosen.value = Chosen(null, pin)
        viewModelScope.launch {
            val undo = vehicles.swap(pin.id, option)
            // The pin itself goes when the other one is under way: then it is still about the vehicle.
            val isPinGone = undo == null || undo.after.none { it.id == pin.id && it.removal == null }
            if (isPinGone && !isAboutVehicle) chosen.value = before
            followVehicle()
            if (undo != null) edits.emit(ParkingEdit(ParkingUndo.Placed(undo), ParkingEdit.Kind.SWAPPED, isAboutVehicle))
        }
    }

    /** The shown vehicle is no longer tracked, which leaves the answer about another one. */
    fun remove() {
        val id = uiState.value.shown?.vehicle?.takeIf { it.isTracked }?.id ?: return
        broughtBack = null
        mode.value = HomeMode.ANSWER
        viewModelScope.launch {
            // Leaving the app at once doesn't leave it half removed.
            val undo = withContext(NonCancellable) { vehicles.remove(id) }
            edits.emit(ParkingEdit(undo?.let(ParkingUndo::Removed), ParkingEdit.Kind.REMOVED))
        }
    }

    /** [parking] is the same one, but exactly at [place]. */
    fun move(parking: Parking, place: Place) {
        mode.value = HomeMode.ANSWER
        viewModelScope.launch { edits.emit(ParkingEdit(actions.move(parking, place))) }
    }

    /** The user pointed out where it is parked now. */
    fun placeAt(place: Place) = correct { vehicle -> actions.parkedAt(vehicle, place, clock.millis()) }

    private fun correct(parking: Parking? = null, edit: suspend (Vehicle) -> ParkingUndo.Placed?) {
        val state = uiState.value
        mode.value = HomeMode.ANSWER
        viewModelScope.launch {
            val vehicle = state.shown?.vehicle ?: onlyVehicle(state.shown, parking?.transport) ?: parking?.vehicle
                // Without anything to go by it is most likely a car.
                ?: Vehicle(0, parking?.transport ?: Transport.VEHICLE, clock.millis())
            val undo = edit(vehicle)
            undo?.pins?.after?.last()?.vehicle?.let { chosen.value = Chosen(it.id) }
            edits.emit(ParkingEdit(undo))
        }
    }

    /**
     * The tracked vehicle that a correction is about when the [shown] parking doesn't tell, as a parking mark or none at all doesn't: the
     * only one there is, or of the [transport] if that is known.
     */
    private suspend fun onlyVehicle(shown: Parking?, transport: Transport?): Vehicle? {
        if (shown != null && shown.source !is ParkingSource.Mark) return null
        return vehicles.tracked.first().filter { transport == null || it.transport == transport }.singleOrNull()
    }

    fun undo(edit: ParkingEdit) {
        val undo = edit.undo ?: return
        val before = chosen.value
        // Back to the parking whose vehicle was changed. Any other correction is about the vehicle, and what is shown may be gone now.
        if (!edit.isAboutVehicle) chosen.update { if (it?.source == null) it else it.copy(key = null) }
        viewModelScope.launch {
            broughtBack = undo.removed?.id
            val isUndone = withContext(NonCancellable) { actions.undo(undo) }
            if (!isUndone) broughtBack = null
            followVehicle()
            if (chosen.value?.key == null) chosen.value = before
            if (!isUndone) edits.emit(ParkingEdit(null))
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
        const val OPEN_PIN = "openPin"
        const val OPEN_MARK = "openMark"
    }
}
