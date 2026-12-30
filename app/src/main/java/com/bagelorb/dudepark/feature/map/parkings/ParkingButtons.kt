package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.parkings.Parking

/** What puts a wrong parking right: another vehicle or another place; null for what can't be done to it. */
internal class ParkingCorrections(val onSwap: (() -> Unit)?, val onMove: (() -> Unit)?)

/** What can be corrected here, where [onSwap] opens and closes the list of what the vehicle can be instead. */
internal fun AboutParking.corrections(onSwap: () -> Unit) = ParkingCorrections(
    onSwap = onSwap.takeIf { state.swap.options.isNotEmpty() },
    // What isn't there any more, or was never set, has no place to correct, but on Home it can be parked elsewhere.
    onMove = edits.details.onMove.takeIf { state.canMove || edits.changesWhatLeft },
)

/** The way to [parking], and next to it what else there is to do: [onItWasHere] for what left, and the [corrections]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ParkingButtons(parking: Parking, corrections: ParkingCorrections?, onItWasHere: (() -> Unit)? = null) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { context.navigateTo(parking) }) { Text(stringResource(R.string.parking_navigate)) }
        SideButton(R.string.home_mark_parked, onItWasHere)
        SideButton(R.string.swap_open, corrections?.onSwap)
        SideButton(R.string.change_location, corrections?.onMove)
    }
}

@Composable
private fun SideButton(label: Int, onClick: (() -> Unit)?) {
    if (onClick != null) TextButton(onClick = onClick) { Text(stringResource(label)) }
}
