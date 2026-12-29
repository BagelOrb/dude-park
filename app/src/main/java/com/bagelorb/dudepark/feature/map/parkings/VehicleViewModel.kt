package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.ParkingFinder
import com.bagelorb.dudepark.core.pictures.PictureFormat
import com.bagelorb.dudepark.core.pictures.PictureReader
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.feature.map.pinLooksOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [name] is what the user called it and [plate] its number plate, "" when that is nothing yet; [trackedId] is its id if it is tracked. */
data class VehicleUiState(
    val name: String,
    val look: PinLook,
    val isPictureRefused: Boolean = false,
    val trackedId: Long? = null,
    val plate: String = "",
)

/** The name, the number plate and the look of the vehicle at one pin. Every choice is stored at once. */
class VehicleViewModel(
    private val pinId: Long,
    parkings: ParkingFinder,
    private val actions: VehicleActions,
    private val pictures: PictureReader,
    private val settings: SettingsAccess,
) : ViewModel() {
    private val isPictureRefused = MutableStateFlow(false)

    /** Null until the pin has been read, and when it is gone or its vehicle was removed. */
    val uiState: StateFlow<VehicleUiState?> =
        combine(parkings.parking(ParkingSource.Pin(pinId)), settings.settings, isPictureRefused) { parking, current, isRefused ->
            parking?.takeUnless { it.vehicle?.isFormer == true }?.let {
                val trackedId = it.vehicle?.takeIf(Vehicle::isTracked)?.id
                VehicleUiState(it.vehicle?.name.orEmpty(), it.look(pinLooksOf(current)), isRefused, trackedId, it.vehicle?.plate.orEmpty())
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    fun rename(name: String) = edit { it.copy(name = name.trim().ifEmpty { null }) }

    fun setPlate(plate: String) = edit { it.copy(plate = plate.trim().ifEmpty { null }) }

    /** A logo instead of the picture, if there is one. */
    fun chooseIcon(icon: PinIcon) = edit { it.copy(icon = icon.option, picture = null) }

    fun chooseColor(color: PinColor) = edit { it.copy(color = color.option) }

    fun removePicture() = edit { it.copy(picture = null) }

    fun remove() {
        val id = uiState.value?.trackedId ?: return
        store { actions.remove(id) }
    }

    fun usePicture(uri: String) {
        store {
            val current = settings.settings.value
            val pixels = current[SettingKeys.PINS_VEHICLE_PICTURE_PIXELS]
            val format = PictureFormat(pixels, current[SettingKeys.PINS_PICTURE_QUALITY], isSquare = true)
            val picture = pictures.read(uri, format)
            isPictureRefused.value = picture == null
            if (picture != null) actions.edit(pinId) { it.copy(picture = picture) }
        }
    }

    private fun edit(change: (Vehicle) -> Vehicle) {
        isPictureRefused.value = false
        store { actions.edit(pinId, change) }
    }

    /** Leaving the screen at once doesn't stop [block]: what was typed or chosen counts. */
    private fun store(block: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { block() } }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
