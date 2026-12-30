package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.core.ui.dashedCircle
import com.bagelorb.dudepark.domain.parkings.Parking

/** What the sheet on the home map does. */
class HomeSheetActions(
    val onChoose: (Parking) -> Unit,
    val onMode: (HomeMode) -> Unit,
    val onItWasHere: (Parking) -> Unit,
    /** One of the detected places was chosen in *Change location*. */
    val onPick: (Parking) -> Unit,
    /** The list of the detected places came into view. */
    val onUnfold: () -> Unit,
    /** The place in the middle of the map is where it is parked, or where the pin that is being moved stands exactly. */
    val onSet: () -> Unit,
    val onAdd: () -> Unit,
    /** Starts looking for where a drive or ride ends; null while the app does that already. */
    val onFind: (() -> Unit)?,
)

/** The editor of the shown vehicle, which its icon opens and closes; [onToggle] is null for what can't be edited. */
internal class VehicleToggle(val isOpen: Boolean, val onToggle: (() -> Unit)?)

/**
 * The part of the sheet that is always in view: the answer and what one does with it, or *Change location*. The [corrections] are only
 * for the raised sheet: in the low one they would be in the way of finding the vehicle.
 */
@Composable
internal fun HomeAnswer(
    state: HomeUiState,
    actions: HomeSheetActions,
    vehicle: VehicleToggle,
    corrections: ParkingCorrections?,
    modifier: Modifier = Modifier,
    insteadOfNoParking: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = state.shown
        when {
            state.mode == HomeMode.CHANGE_LOCATION -> ChangeLocation(state, actions)
            state.current == null -> Text(stringResource(R.string.home_loading))
            shown == null -> if (insteadOfNoParking != null) insteadOfNoParking() else NoParking(actions)
            else -> Answer(state, shown, actions, vehicle, corrections)
        }
    }
}

@Composable
private fun Answer(
    state: HomeUiState,
    shown: Parking,
    actions: HomeSheetActions,
    vehicle: VehicleToggle,
    corrections: ParkingCorrections?,
) {
    if (state.answers.size > 1) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.answers.forEach { answer ->
                FilterChip(
                    selected = answer.key == shown.key,
                    onClick = { actions.onChoose(answer) },
                    label = { Text(nameText(answer)) },
                    leadingIcon = { PinBadge(answer.look(state.looks), size = 24.dp, isFaded = answer.leftMillis != null) },
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val look = shown.look(state.looks)
        val isLeft = shown.leftMillis != null
        val onIcon = vehicle.onToggle
        if (onIcon == null) PinBadge(look, isFaded = isLeft) else EditablePinBadge(look, isLeft, vehicle.isOpen, onIcon)
        Column(Modifier.weight(1f)) {
            Text(nameText(shown), style = MaterialTheme.typography.titleLarge)
            PlateText(shown)
            Text(sinceText(shown), style = MaterialTheme.typography.bodyLarge)
        }
        DetailsButton(isOpen = state.mode == HomeMode.DETAILS, actions.onMode)
    }
    state.latestLoc?.let { Text(distanceText(shown, it), style = MaterialTheme.typography.bodyMedium) }
    val onItWasHere = { actions.onItWasHere(shown) }
    ParkingButtons(shown, corrections, onItWasHere.takeIf { shown.leftMillis != null })
}

/** Does what dragging the sheet does, for who doesn't think of that or can't. */
@Composable
private fun DetailsButton(isOpen: Boolean, onMode: (HomeMode) -> Unit) {
    IconButton(onClick = { onMode(if (isOpen) HomeMode.ANSWER else HomeMode.DETAILS) }) {
        Icon(
            if (isOpen) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
            stringResource(if (isOpen) R.string.home_details_hide else R.string.home_details_show),
        )
    }
}

/** When it was parked, or when it left. */
@Composable
private fun sinceText(parking: Parking): String =
    parking.leftMillis?.let { stringResource(R.string.parking_left_at, agoText(it)) } ?: agoText(parking.timeMillis)

/** Before the app knows anything. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NoParking(actions: HomeSheetActions) {
    Text(stringResource(R.string.home_no_parking), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(R.string.home_no_parking_explained), style = MaterialTheme.typography.bodyMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = actions.onAdd) { Text(stringResource(R.string.add_title)) }
        if (actions.onFind != null) {
            TextButton(onClick = actions.onFind) { Text(stringResource(R.string.home_start)) }
        } else {
            TextButton(onClick = { actions.onMode(HomeMode.CHANGE_LOCATION) }) { Text(stringResource(R.string.set_location)) }
        }
    }
}
