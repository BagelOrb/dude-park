package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.HistoryPage
import com.bagelorb.dudepark.core.parkings.ParkingUndo
import com.bagelorb.dudepark.core.parkings.TripHistory
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.history.HistoryEntry
import com.bagelorb.dudepark.domain.history.HistoryFilter
import com.bagelorb.dudepark.domain.history.OfVehicle
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class HistoryUiState(
    val filter: HistoryFilter,
    val looks: Map<Transport, PinLook>,
    /** How many trips are on the map at once. */
    val onMap: Int,
    /** All vehicles that a trip can be of, the removed ones among them. */
    val vehicles: List<Vehicle> = emptyList(),
    /** What was found so far, the newest first. */
    val entries: List<HistoryEntry> = emptyList(),
    val isLoading: Boolean = true,
) {
    val selected: HistoryEntry? get() = entries.firstOrNull { it.item.key == filter.kept }

    /** The one it is about, or null for all or none. */
    val vehicle: Vehicle? get() = (filter.of as? OfVehicle.One)?.let { of -> vehicles.firstOrNull { it.id == of.id } }
}

/** The trips, at first those of the vehicle with [vehicleId] unless that is null, of which one can be chosen to say what it was with. */
class HistoryViewModel(
    history: TripHistory,
    private val vehicles: VehicleActions,
    settings: SettingsAccess,
    vehicleId: Long?,
) : ViewModel() {
    private val onMap = settings.settings.value[SettingKeys.PINS_HISTORY_TRIPS]
    private val filter = MutableStateFlow(HistoryFilter(vehicleId?.let(OfVehicle::One) ?: OfVehicle.Any))
    private val wanted = MutableStateFlow(onMap)
    private val edits = MutableSharedFlow<ParkingEdit>()

    /** What came of each change. */
    val outcomes: Flow<ParkingEdit> = edits

    /** What was found last, for who comes back to the screen after a while. */
    private var lastRead: Pair<HistoryFilter, HistoryPage?> = filter.value to null

    @OptIn(ExperimentalCoroutinesApi::class)
    private val pages: Flow<Pair<HistoryFilter, HistoryPage?>> = combine(filter, wanted, ::Pair).distinctUntilChanged()
        .flatMapLatest { (filter, wanted) -> history.read(filter, wanted).map { filter to it } }
        .onEach { lastRead = it }
        .onStart<Pair<HistoryFilter, HistoryPage?>> { emit(lastRead) }

    val uiState: StateFlow<HistoryUiState> =
        combine(filter, pages, vehicles.known, settings.settings) { filter, (of, read), known, now ->
            // What was found for another vehicle isn't of this one.
            val page = read?.takeIf { of.of == filter.of && of.also == filter.also }
            HistoryUiState(filter, pinLooksOf(now), onMap, known, page?.entries.orEmpty(), isLoading = page?.isDone != true)
        }.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            HistoryUiState(filter.value, pinLooksOf(settings.settings.value), onMap),
        )

    /** Shows the trips [of] a vehicle, or of any. */
    fun show(of: OfVehicle) = refilter { it.copy(of = of, kept = null) }

    /** Shows or hides walking or standing still. */
    fun toggle(activityClass: ActivityClass) = refilter {
        it.copy(also = if (activityClass in it.also) it.also - activityClass else it.also + activityClass, kept = null)
    }

    private fun refilter(change: (HistoryFilter) -> HistoryFilter) {
        wanted.value = onMap
        filter.update(change)
    }

    /** The list is in view down to the entry at [index]: some more are looked up before the end is reached. */
    fun onSeen(index: Int) = wanted.update { maxOf(it, index + 1 + (onMap + 1) / 2) }

    /** Selects the entry with this [key], or none. */
    fun select(key: String?) = filter.update { it.copy(kept = key) }

    /** The selected trip was with [vehicle], or with none that is tracked. */
    fun assign(vehicle: Vehicle?) {
        val trip = uiState.value.selected?.item?.trip ?: return
        viewModelScope.launch {
            // Leaving the app at once doesn't leave it half done.
            val undo = withContext(NonCancellable) { vehicles.assign(trip, vehicle) }
            edits.emit(ParkingEdit(undo?.let(ParkingUndo::Placed), ParkingEdit.Kind.ASSIGNED))
        }
    }

    fun undo(edit: ParkingEdit) {
        val undo = edit.undo as? ParkingUndo.Placed ?: return
        viewModelScope.launch {
            if (!withContext(NonCancellable) { vehicles.undo(undo.pins) }) edits.emit(ParkingEdit(null))
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
