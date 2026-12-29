package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource

/** What *Change location* is at: the mode it leads [back] to and the detected place that is [picked]. */
internal data class LocationChange(val back: HomeMode = HomeMode.ANSWER, val picked: ParkingSpot? = null)

/**
 * *Set* in *Change location*. A picked detected place is where it is, since that place's time. Else it is at [centre], the point under
 * the pin: what is still there keeps its parking and is moved there by [move]; what left or is a mere ride end, or a first vehicle, is
 * parked there now.
 */
internal fun HomeViewModel.setLocation(centre: Place?, move: (ParkingSpot, Place) -> Unit) {
    val state = uiState.value
    val spot = state.shown
    val picked = state.picked
    when {
        picked != null -> correctTo(picked)
        centre == null -> Unit // the map is not there yet
        spot != null && spot.leftMillis == null && spot.source !is SpotSource.RideEnd -> {
            move(spot, centre)
            setMode(state.back)
        }
        else -> placeAt(centre)
    }
}

/**
 * A tap on an answer in *Change location*. The one it is about ends it, as if it had never begun. With another it is as in *Change
 * vehicle*, when that is one of its [options]: the two were mixed up. [onSwap] is told, as another spot is shown then.
 */
internal fun HomeViewModel.chooseInstead(answer: ParkingSpot, options: List<SwapOption>, onSwap: () -> Unit = {}) {
    val state = uiState.value
    if (answer.key == state.shown?.key) return setMode(state.back)
    val option = options.of(answer) ?: return
    onSwap()
    swap(option)
}

/** The one of these options that is the vehicle at [spot]. */
private fun List<SwapOption>.of(spot: ParkingSpot): SwapOption? =
    firstOrNull { it is SwapOption.Other && SpotSource.Pin(it.pin.id) == spot.source }

/** Sets the mode, with a [map] that starts at what is shown, also after the user moved it before. */
internal fun HomeViewModel.setModeOn(map: SpotMapState, mode: HomeMode) {
    if (mode == HomeMode.CHANGE_LOCATION) map.goBack()
    setMode(mode)
}

/** The bottom of *Change location*, while the map moves under the pin: *Set*, *Cancel* and the detected places. */
@Composable
internal fun ChangeLocation(state: HomeUiState, actions: HomeSheetActions) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = actions.onSet) { Text(stringResource(R.string.place_set)) }
        TextButton(onClick = { actions.onMode(state.back) }) { Text(stringResource(R.string.settings_cancel)) }
    }
    DetectedPlaces(state.others, state.picked, actions.onPick)
}
