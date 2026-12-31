package com.bagelorb.dudepark.feature.map.parkings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.domain.parkings.Parking

/** What can be open over a parking, about its vehicle. */
internal enum class VehiclePopup { EDITOR, SWAP, DELETE }

/**
 * Which [VehiclePopup] is open, if any. The editor is so again when Android ended the app behind the camera app; the others would come up
 * unasked, when their vehicle is shown again.
 */
@Composable
internal fun rememberVehiclePopup(): MutableState<VehiclePopup?> = rememberSaveable(saver = PopupSaver) { mutableStateOf(null) }

private val PopupSaver = Saver<MutableState<VehiclePopup?>, Boolean>(
    save = { it.value == VehiclePopup.EDITOR },
    restore = { isEditorOpen -> mutableStateOf(VehiclePopup.EDITOR.takeIf { isEditorOpen }) },
)

/**
 * What the menu beside the name of a vehicle does: its trips, another vehicle, another place, or no longer following it; null for what
 * can't be done.
 */
internal class VehicleActionsMenu(
    val onHistory: (() -> Unit)?,
    val onSwap: (() -> Unit)?,
    val onMove: (() -> Unit)?,
    val onDelete: (() -> Unit)?,
)

/** What can be done to the vehicle of [parking], for which a [popup] opens, and [onHistory] where that leads to its trips. */
internal fun AboutParking.menuOf(
    parking: Parking,
    popup: MutableState<VehiclePopup?>,
    onHistory: (() -> Unit)? = null,
) = VehicleActionsMenu(
    onHistory,
    onSwap = { popup.value = VehiclePopup.SWAP }.takeIf { state.swap.options.isNotEmpty() },
    // What isn't there any more, or was never set, has no place to correct, but on Home it can be parked elsewhere.
    onMove = edits.details.onMove.takeIf { state.canMove || edits.changesWhatLeft },
    // A guess is no vehicle that one has.
    onDelete = { popup.value = VehiclePopup.DELETE }.takeIf { edits.onRemoveVehicle != null && parking.vehicle?.isTracked == true },
)

/** The button that opens the [menu]; nothing when that would be empty. */
@Composable
internal fun VehicleMenuButton(menu: VehicleActionsMenu) {
    if (listOf(menu.onHistory, menu.onSwap, menu.onMove, menu.onDelete).all { it == null }) return
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Entry(@StringRes label: Int, onClick: (() -> Unit)?) {
        if (onClick == null) return
        val onChoose = {
            isOpen = false
            onClick()
        }
        DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = onChoose)
    }
    Box {
        IconButton(onClick = { isOpen = true }) { Icon(Icons.Filled.MoreVert, stringResource(R.string.vehicle_menu)) }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            Entry(R.string.history_title, menu.onHistory)
            Entry(R.string.swap_open, menu.onSwap)
            Entry(R.string.change_location, menu.onMove)
            Entry(R.string.vehicle_delete, menu.onDelete)
        }
    }
}

/** The [popup] about the vehicle of [parking] that is open, over what is shown of that. */
@Composable
internal fun VehiclePopups(about: AboutParking, parking: Parking, popup: MutableState<VehiclePopup?>) {
    val edits = about.edits
    val onClose = { popup.value = null }
    when (popup.value) {
        null -> Unit
        VehiclePopup.EDITOR -> edits.vehicleAt(parking)?.let { VehicleEditor(it, onClose) }
        VehiclePopup.SWAP -> if (about.state.swap.options.isNotEmpty()) {
            SwapDialog(about.state, parking, edits.swaps.onSwap, onClose)
        } else {
            LaunchedEffect(Unit) { onClose() } // nor does it come back with new ones
        }
        VehiclePopup.DELETE -> edits.onRemoveVehicle?.let { DeleteDialog(nameText(parking), it, onClose) }
    }
}

/** Asks whether to stop following the vehicle that is called [name]. */
@Composable
private fun DeleteDialog(name: String, onDelete: () -> Unit, onClose: () -> Unit) {
    val onYes = {
        onClose()
        onDelete()
    }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onYes) { Text(stringResource(R.string.vehicle_delete_yes)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.settings_cancel)) } },
        title = { Text(stringResource(R.string.vehicle_delete_title, name)) },
        text = { Text(stringResource(R.string.vehicle_delete_explained)) },
    )
}
