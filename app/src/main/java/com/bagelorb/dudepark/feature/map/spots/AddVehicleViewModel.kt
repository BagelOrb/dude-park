package com.bagelorb.dudepark.feature.map.spots

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.location.LocationSource
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.model.isGuess
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.spots.SpotFinder
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.isGuess
import com.bagelorb.dudepark.feature.map.pinLooksOf
import java.time.Clock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AddVehicleUiState(
    val name: String = "",
    val plate: String = "",
    val transport: Transport = Transport.VEHICLE,
    /** The places the app found, where no tracked vehicle stands; null while they are looked for. */
    val places: List<ParkingSpot>? = null,
    /** The one of the [places] where it stands, or null when the user points it out. */
    val chosen: ParkingSpot? = null,
    val latestLoc: Loc? = null,
    val looks: Map<Transport, PinLook>,
    /** How wide the map around the phone is. */
    val mapMeters: Int,
    /** The screen should show the system permission dialog, then call [AddVehicleViewModel.onPermissionPromptShown]. */
    val permissionPromptPending: Boolean = false,
    val isRefused: Boolean = false,
    /** It has been added, so there is nothing left to do here. */
    val isDone: Boolean = false,
) {
    /** What it looks like on the map once it is added. */
    val look: PinLook get() = looks.getValue(transport)
}

/** Adding a car or bicycle: where the user points on the map or at one of the places the app found. */
class AddVehicleViewModel(
    private val spots: SpotFinder,
    private val actions: SpotActions,
    private val vehicles: VehicleActions,
    private val location: LocationSource,
    latestLoc: Flow<Loc?>,
    settings: SettingsAccess,
    private val clock: Clock,
) : ViewModel() {
    private val local = settings.settings.value.let {
        MutableStateFlow(AddVehicleUiState(looks = pinLooksOf(it), mapMeters = it[SettingKeys.PINS_ADD_MAP_METERS]))
    }
    private var isAdding = false

    private val places: Flow<List<ParkingSpot>?> = flow {
        emit(null)
        emitAll(spots.others(shown = spots.current.first().parked.filterNot { it.isGuess }))
    }

    val uiState: StateFlow<AddVehicleUiState> = combine(local, places, latestLoc) { local, places, recorded ->
        local.copy(places = places, latestLoc = local.latestLoc ?: recorded)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    init {
        locate(asksPermission = true)
    }

    fun onPermissionPromptShown() = local.update { it.copy(permissionPromptPending = false) }

    /** The system permission dialog was closed. Without the permission the user moves the map. */
    fun onPermissionResult() = locate(asksPermission = false)

    private fun locate(asksPermission: Boolean) {
        viewModelScope.launch {
            location.lastKnownLoc()?.let { loc -> local.update { it.copy(latestLoc = loc) } }
            when (val result = location.currentLoc()) {
                is LocResult.Received -> local.update { it.copy(latestLoc = result.loc) }
                is LocResult.PermissionMissing -> local.update { it.copy(permissionPromptPending = asksPermission) }
                LocResult.GpsOff, LocResult.NoLoc -> Unit
            }
        }
    }

    fun rename(name: String) = local.update { it.copy(name = name) }

    fun setPlate(plate: String) = local.update { it.copy(plate = plate) }

    fun chooseTransport(transport: Transport) = local.update { it.copy(transport = transport) }

    /** It stands at [spot], and is what the app thought it to be there; null to point out a place after all. */
    fun choose(spot: ParkingSpot?) = local.update { it.copy(chosen = spot, transport = spot?.transport ?: it.transport) }

    /** Adds it at the chosen place, or else where the user points, at [place]. */
    fun addAt(place: Place) {
        if (isAdding) return
        isAdding = true
        val state = uiState.value
        val (name, plate) = listOf(state.name, state.plate).map { it.trim().ifEmpty { null } }
        val vehicle = Vehicle(0, state.transport, clock.millis(), name, plate = plate)
        viewModelScope.launch {
            // Leaving the screen at once doesn't stop it.
            val isDone = withContext(NonCancellable) { store(vehicle, state.chosen, place) }
            isAdding = isDone // once is enough, also while the screen is still closing
            local.update { it.copy(isDone = isDone, isRefused = !isDone) }
        }
    }

    /** Whether [vehicle] stands at the [chosen] spot now, or without one at [place]. */
    private suspend fun store(vehicle: Vehicle, chosen: ParkingSpot?, place: Place): Boolean {
        if (chosen == null) return actions.parkedAt(vehicle, place, clock.millis()) != null
        // It is what stood there all along, so its earlier parkings are of it too.
        val guess = chosen.vehicle?.takeIf { it.isGuess && it.transport == vehicle.transport }
        val pin = actions.confirm(guess ?: vehicle, chosen)?.placedPin ?: return false
        if (guess != null && (vehicle.name != null || vehicle.plate != null)) {
            vehicles.edit(pin) { it.copy(name = vehicle.name, plate = vehicle.plate) }
        }
        return true
    }
}
