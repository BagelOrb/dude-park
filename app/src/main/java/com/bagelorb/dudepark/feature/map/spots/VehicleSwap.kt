package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.standsAt
import com.bagelorb.dudepark.domain.spots.ParkingSpot

/** Saying that a spot is of another vehicle, and taking that back. */
class SwapEdits(val onSwap: (SwapOption) -> Unit, val onUndo: () -> Unit)

/** For when the app took the wrong one of two that stood close together: a button that opens the list of what it can be instead. */
@Composable
internal fun VehicleSwap(state: SpotUiState, spot: ParkingSpot, edits: SwapEdits) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    if (state.swap.undo != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.swap_done))
            TextButton(onClick = edits.onUndo) { Text(stringResource(R.string.map_edit_undo)) }
        }
    }
    if (state.swap.isTooLateToUndo) Text(stringResource(R.string.swap_too_late))
    if (state.swap.options.isEmpty()) return
    if (isOpen) {
        SwapOptions(state, spot) { option ->
            isOpen = false
            option?.let(edits.onSwap)
        }
    } else {
        TextButton(onClick = { isOpen = true }) { Text(stringResource(R.string.swap_open)) }
    }
}

/** [onChosen] gets null when it was the right one after all. */
@Composable
internal fun SwapOptions(state: SpotUiState, spot: ParkingSpot, onChosen: (SwapOption?) -> Unit) {
    val transport = spot.transport ?: return
    Text(stringResource(R.string.swap_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.swap_explained), style = MaterialTheme.typography.bodyMedium)
    state.swap.options.forEach { option ->
        val vehicle = vehicleOf(option)
        ListItem(
            headlineContent = { Text(optionText(option, transport)) },
            supportingContent = { Text(whereText(option, spot)) },
            leadingContent = { state.looks[transport]?.let { PinBadge(if (option is SwapOption.New) it else it.of(vehicle)) } },
            modifier = Modifier.clickable { onChosen(option) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
    TextButton(onClick = { onChosen(null) }) { Text(stringResource(R.string.settings_cancel)) }
}

private fun vehicleOf(option: SwapOption): Vehicle? = when (option) {
    is SwapOption.Other -> option.pin.vehicle
    is SwapOption.Own -> option.vehicle
    SwapOption.New, SwapOption.NotMine -> null
}

@Composable
private fun optionText(option: SwapOption, transport: Transport): String = when (option) {
    is SwapOption.Other, is SwapOption.Own -> nameText(vehicleOf(option), transport)
    SwapOption.New -> stringResource(R.string.swap_new)
    SwapOption.NotMine -> stringResource(R.string.swap_not_mine)
}

@Composable
private fun whereText(option: SwapOption, spot: ParkingSpot): String = when (option) {
    is SwapOption.Other -> {
        val left = option.pin.removal
        val meters = metersBetween(spot.place, option.pin.standsAt)
        if (left != null) {
            stringResource(R.string.swap_under_way, momentText(left.atMillis))
        } else {
            stringResource(R.string.swap_parked, momentText(option.pin.timeMillis), metersText(meters))
        }
    }
    is SwapOption.Own -> stringResource(R.string.swap_known)
    SwapOption.New -> stringResource(R.string.swap_new_explained)
    SwapOption.NotMine -> stringResource(R.string.swap_not_mine_explained)
}
