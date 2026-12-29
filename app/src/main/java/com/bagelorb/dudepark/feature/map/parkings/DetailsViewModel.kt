package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.parkings.ParkingDetails
import com.bagelorb.dudepark.core.pictures.PictureFormat
import com.bagelorb.dudepark.core.pictures.PictureReader
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.SettingsAccess
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DetailsUiState(
    val photo: Picture? = null,
    val isPhotoRefused: Boolean = false,
    /** Whether the user is looking for the exact place on the map. */
    val isMoving: Boolean = false,
    /** Where the pin was before it was moved here. */
    val movedFrom: Place? = null,
)

/** The exact place, the note and the photo of the parking known from [source]. Every change is stored at once. */
class DetailsViewModel(
    private val source: ParkingSource,
    private val details: ParkingDetails,
    private val pictures: PictureReader,
    private val settings: SettingsAccess,
) : ViewModel() {
    private val edited = MutableStateFlow(DetailsUiState())

    val uiState: StateFlow<DetailsUiState> = combine(edited, details.photo(source)) { state, photo -> state.copy(photo = photo) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), DetailsUiState())

    fun startMoving() = edited.update { it.copy(isMoving = true) }

    fun stopMoving() = edited.update { it.copy(isMoving = false) }

    fun move(parking: Parking, place: Place) {
        stopMoving()
        store { if (details.move(parking, place)) edited.update { it.copy(movedFrom = parking.place) } }
    }

    fun undoMove(parking: Parking) {
        val from = edited.value.movedFrom ?: return
        store {
            details.move(parking, from)
            edited.update { it.copy(movedFrom = null) }
        }
    }

    /** The details are closed: what was done in them is no longer to be undone or told. */
    fun forget() = edited.update { DetailsUiState() }

    fun setNote(note: String) = store { details.setNote(source, note.trim()) }

    fun usePhoto(uri: String) = store {
        val current = settings.settings.value
        val format = PictureFormat(current[SettingKeys.PINS_SPOT_PHOTO_PIXELS], current[SettingKeys.PINS_PICTURE_QUALITY])
        val photo = pictures.read(uri, format)
        edited.update { it.copy(isPhotoRefused = photo == null) }
        if (photo != null) details.setPhoto(source, photo)
    }

    fun removePhoto() = store { details.setPhoto(source, null) }

    /** Leaving the screen at once doesn't stop [block]: what was typed or chosen counts. */
    private fun store(block: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { block() } }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
