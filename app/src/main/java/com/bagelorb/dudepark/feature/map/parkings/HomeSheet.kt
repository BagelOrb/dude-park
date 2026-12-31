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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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

/** What one does to the shown vehicle: the [menu] beside its name, and what its icon opens, or null when that is no button. */
internal class VehicleButtons(val menu: VehicleActionsMenu, val onIcon: (() -> Unit)?)

/** The part of the sheet that is always in view: the answer and what one does with it, or *Change location*. */
@Composable
internal fun HomeAnswer(
    state: HomeUiState,
    actions: HomeSheetActions,
    vehicle: VehicleButtons?,
    modifier: Modifier = Modifier,
    insteadOfNoParking: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown = state.shown
        when {
            state.mode == HomeMode.CHANGE_LOCATION -> ChangeLocation(state, actions)
            state.current == null -> Text(stringResource(R.string.home_loading))
            shown == null -> if (insteadOfNoParking != null) insteadOfNoParking() else NoParking(actions)
            else -> Answer(state, shown, actions, vehicle)
        }
    }
}

/** So wide that a chip with a long name still leaves the next one in view; the whole name is below it. */
private val CHIP_NAME_MAX = 160.dp

@Composable
private fun Answer(state: HomeUiState, shown: Parking, actions: HomeSheetActions, vehicle: VehicleButtons?) {
    Vehicles(state, shown, actions)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val look = shown.look(state.looks)
        val isLeft = shown.leftMillis != null
        VehicleBadge(look, isLeft, vehicle?.onIcon)
        Column(Modifier.weight(1f)) {
            Text(nameText(shown), style = MaterialTheme.typography.titleLarge)
            PlateText(shown)
            Text(sinceText(shown), style = MaterialTheme.typography.bodyLarge)
        }
        if (vehicle != null) VehicleMenuButton(vehicle.menu)
    }
    // Nothing leads to where a vehicle no longer is, but it can be there after all.
    val onItWasHere = { actions.onItWasHere(shown) }.takeIf { shown.leftMillis != null }
    val loc = state.latestLoc
    if (loc != null && onItWasHere == null) Text(distanceText(shown, loc), style = MaterialTheme.typography.bodyMedium)
    ParkingButton(shown, canShare = state.mode == HomeMode.DETAILS, onItWasHere)
}

/**
 * The vehicles to choose from, also when there is only one, with the one that is shown in view. The newest is the last of them.
 * Adding another comes after it, and scrolls along.
 */
@Composable
private fun Vehicles(state: HomeUiState, shown: Parking, actions: HomeSheetActions) {
    val nameWidth = Modifier.widthIn(max = CHIP_NAME_MAX)
    val listed = state.listed
    val addView = remember { BringIntoViewRequester() }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listed.forEach { answer ->
            key(answer.key) {
                val isShown = answer.key == shown.key
                val view = remember { BringIntoViewRequester() }
                LaunchedEffect(isShown) {
                    if (!isShown) return@LaunchedEffect
                    // Ending right at the edge, the last one would hide that adding another comes after it.
                    if (answer.key == listed.last().key) addView.bringIntoView()
                    view.bringIntoView()
                }
                FilterChip(
                    selected = isShown,
                    onClick = { actions.onChoose(answer) },
                    label = { Text(nameText(answer), nameWidth, overflow = TextOverflow.Ellipsis, maxLines = 1) },
                    modifier = Modifier.bringIntoViewRequester(view),
                    leadingIcon = { PinBadge(answer.look(state.looks), size = 24.dp, isFaded = answer.leftMillis != null) },
                )
            }
        }
        AssistChip(
            onClick = actions.onAdd,
            label = { Icon(Icons.Filled.Add, stringResource(R.string.add_title)) },
            modifier = Modifier.bringIntoViewRequester(addView),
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
