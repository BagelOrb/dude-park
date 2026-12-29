package com.bagelorb.dudepark.feature.map.spots

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource

/** What *Change location* is at: the mode it leads [back] to and the detected place that is [picked]. */
internal data class LocationChange(val back: HomeMode = HomeMode.ANSWER, val picked: ParkingSpot? = null)

/**
 * *Set* in *Change location*. A picked detected place is where it is, since that place's time. Else it is at [centre], the point under
 * the pin: what is still there keeps its parking and is moved there by [move]; what left, a mere ride end or a vehicle without a place is
 * parked there now.
 */
internal fun HomeViewModel.setLocation(centre: Place?, move: (ParkingSpot, Place) -> Unit) {
    val state = uiState.value
    val spot = state.shownSpot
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

/** Sets the mode, with a [map] that starts at what is shown, also after the user moved it before. */
internal fun HomeViewModel.setModeOn(map: SpotMapState, mode: HomeMode) {
    if (mode == HomeMode.CHANGE_LOCATION) map.goBack()
    setMode(mode)
}

/** Picks the detected place [spot] and puts it under the pin of [map]. */
internal fun HomeViewModel.pickOn(map: SpotMapState, spot: ParkingSpot) {
    map.onPan() // a search for my location would take the map away again
    map.centreOn(spot.place.toGeoPoint())
    pick(spot)
}

/** Dragging the [map] away from a detected place is pointing out another. */
@Composable
internal fun UnpicksWhenPanned(map: SpotMapState, viewModel: HomeViewModel) {
    DisposableEffect(map, viewModel) {
        val unpick = { viewModel.pick(null) }
        map.panListeners += unpick
        onDispose { map.panListeners -= unpick }
    }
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

/** A row that unfolds the detected [places], numbered as on the map; null while they are looked for. */
@Composable
private fun DetectedPlaces(places: List<ParkingSpot>?, picked: ParkingSpot?, onPick: (ParkingSpot) -> Unit) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val hasPlaces = !places.isNullOrEmpty()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = hasPlaces) { isOpen = !isOpen }.heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.detected_places), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        val count = when {
            places == null -> stringResource(R.string.detected_searching)
            places.isEmpty() -> stringResource(R.string.detected_none)
            else -> places.size.toString()
        }
        Text(count, style = MaterialTheme.typography.bodyLarge)
        if (hasPlaces) {
            Icon(
                if (isOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                stringResource(if (isOpen) R.string.detected_hide else R.string.detected_show),
            )
        }
    }
    if (!isOpen || !hasPlaces) return
    BackHandler { isOpen = false }
    // Only so high that the map stays in view above it.
    val height = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height * BELOW_SHARE).toDp() }
    Column(Modifier.heightIn(max = height).verticalScroll(rememberScrollState())) {
        places.orEmpty().forEachIndexed { index, spot ->
            NumberedSpot(index + 1, spot, onClick = { onPick(spot) }, isChosen = spot.source == picked?.source)
        }
    }
}
