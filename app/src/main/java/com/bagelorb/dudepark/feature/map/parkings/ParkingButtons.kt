package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.parkings.Parking

/** What a button above the details of a parking opens in them. */
internal enum class ParkingEditor { VEHICLE, SWAP }

/** The one [ParkingEditor] that is open, if any; only while the details are [shown][isShown]. */
internal class OpenEditor(private val state: MutableState<ParkingEditor?>, isShown: Boolean) {
    val current: ParkingEditor? = state.value.takeIf { isShown }

    fun toggle(editor: ParkingEditor) {
        state.value = editor.takeIf { it != current }
    }

    fun close() {
        state.value = null
    }
}

@Composable
internal fun rememberOpenEditor(isShown: Boolean = true) =
    OpenEditor(rememberSaveable { mutableStateOf<ParkingEditor?>(null) }, isShown)

/** What puts a wrong parking right: another vehicle, with [isSwapOpen] its list, or another place; null for what can't be done to it. */
internal class ParkingCorrections(val isSwapOpen: Boolean, val onSwap: (() -> Unit)?, val onMove: (() -> Unit)?)

/** What can be corrected here; moving it ends what was open in the [editor]. */
internal fun AboutParking.corrections(editor: OpenEditor): ParkingCorrections {
    val onSwap = { editor.toggle(ParkingEditor.SWAP) }
    val onMove = {
        editor.close()
        edits.details.onMove()
    }
    return ParkingCorrections(
        editor.current == ParkingEditor.SWAP,
        onSwap.takeIf { state.swap.options.isNotEmpty() },
        // What isn't there any more, or was never set, has no place to correct, but on Home it can be parked elsewhere.
        onMove.takeIf { state.canMove || edits.changesWhatLeft },
    )
}

/** The way to [parking], or instead of that [onItWasHere] if it is given, and next to it the [corrections]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ParkingButtons(parking: Parking, corrections: ParkingCorrections?, onItWasHere: (() -> Unit)? = null) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onItWasHere != null) {
            Button(onClick = onItWasHere) { Text(stringResource(R.string.home_mark_parked)) }
        } else {
            Button(onClick = { context.navigateTo(parking) }) { Text(stringResource(R.string.parking_navigate)) }
        }
        val onSwap = corrections?.onSwap
        SideButton(R.string.swap_open, onSwap, if (onSwap != null) Modifier.opens(corrections.isSwapOpen, onSwap) else Modifier)
        SideButton(R.string.change_location, corrections?.onMove)
    }
}

@Composable
private fun SideButton(label: Int, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    if (onClick != null) TextButton(onClick = onClick, modifier) { Text(stringResource(label)) }
}

/** Tells a screen reader that a button opens and closes something, and whether that [isOpen]. */
internal fun Modifier.opens(isOpen: Boolean, onToggle: () -> Unit): Modifier = semantics {
    val toggle = {
        onToggle()
        true
    }
    if (isOpen) collapse(action = toggle) else expand(action = toggle)
}
