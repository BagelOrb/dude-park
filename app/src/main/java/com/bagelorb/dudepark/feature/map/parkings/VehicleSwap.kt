package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.standsAt

/** Saying that a parking is of another vehicle, and taking that back. */
class SwapEdits(val onSwap: (SwapOption) -> Unit, val onUndo: () -> Unit)

/** The way back after a choice in the [SwapDialog], where no snackbar has that. */
@Composable
internal fun SwapOutcome(swap: SwapState, onUndo: () -> Unit) {
    if (swap.undo != null) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.swap_done))
            TextButton(onClick = onUndo) { Text(stringResource(R.string.map_edit_undo)) }
        }
    }
    if (swap.isTooLateToUndo) Text(stringResource(R.string.swap_too_late))
}

/** For when the app took the wrong one of two that stood close together: what the vehicle of [parking] can be instead. */
@Composable
internal fun SwapDialog(state: ParkingUiState, parking: Parking, onSwap: (SwapOption) -> Unit, onClose: () -> Unit) {
    val onChosen = { option: SwapOption ->
        onClose()
        onSwap(option)
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel)) } },
        title = { Text(stringResource(R.string.swap_title, nameText(parking))) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { SwapOptions(state, parking, onChosen) } },
    )
}

@Composable
private fun SwapOptions(state: ParkingUiState, parking: Parking, onChosen: (SwapOption) -> Unit) {
    val transport = parking.transport ?: return
    state.swap.options.forEach { option ->
        val vehicle = vehicleOf(option)
        ListItem(
            headlineContent = { Text(optionText(option, transport)) },
            supportingContent = { Text(whereText(option, parking)) },
            leadingContent = { state.looks[transport]?.let { PinBadge(if (option is SwapOption.New) it else it.of(vehicle)) } },
            modifier = Modifier.clickable { onChosen(option) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
    }
}

private fun vehicleOf(option: SwapOption): Vehicle? = when (option) {
    is SwapOption.Other -> option.pin.vehicle
    is SwapOption.Unparked -> option.vehicle
    SwapOption.New -> null
}

@Composable
private fun optionText(option: SwapOption, transport: Transport): String = when (option) {
    is SwapOption.Other, is SwapOption.Unparked -> nameText(vehicleOf(option), transport)
    SwapOption.New -> stringResource(R.string.swap_new)
}

@Composable
private fun whereText(option: SwapOption, parking: Parking): String = when (option) {
    is SwapOption.Other -> {
        val left = option.pin.removal
        val meters = metersBetween(parking.place, option.pin.standsAt)
        if (left != null) {
            stringResource(R.string.swap_under_way, momentText(left.atMillis))
        } else {
            stringResource(R.string.swap_parked, momentText(option.pin.timeMillis), metersText(meters))
        }
    }
    is SwapOption.Unparked -> stringResource(R.string.swap_unparked)
    SwapOption.New -> stringResource(R.string.swap_new_explained)
}
