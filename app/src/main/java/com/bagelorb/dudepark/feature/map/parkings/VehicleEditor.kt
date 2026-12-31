package com.bagelorb.dudepark.feature.map.parkings

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.settingOptionStringName
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.core.ui.stringByName

/** What the vehicle at a pin is called and looks like now, and what can be chosen for it. */
class VehicleEdits(
    val state: VehicleUiState,
    val onRename: (String) -> Unit,
    val onPlate: (String) -> Unit,
    val onIcon: (PinIcon) -> Unit,
    val onColor: (PinColor) -> Unit,
    val onRemovePicture: () -> Unit,
    val picker: PicturePicker,
)

/** What [viewModel] knows and does; null until it has read the pin. */
@Composable
internal fun vehicleEditsOf(viewModel: VehicleViewModel): VehicleEdits? {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Also while there is nothing to show: the answer of the camera app can come first.
    val picker = rememberPicturePicker(viewModel::usePicture)
    return state?.let {
        VehicleEdits(
            it, viewModel::rename, viewModel::setPlate, viewModel::chooseIcon, viewModel::chooseColor, viewModel::removePicture,
            picker,
        )
    }
}

/** The vehicle's icon, faded when it has left; with [onEdit] it is a button with a pencil on it, which opens the [VehicleEditor]. */
@Composable
internal fun VehicleBadge(look: PinLook, isFaded: Boolean, onEdit: (() -> Unit)?) {
    if (onEdit == null) PinBadge(look, size = 56.dp, isFaded = isFaded) else EditablePinBadge(look, isFaded, onEdit)
}

@Composable
private fun EditablePinBadge(look: PinLook, isFaded: Boolean, onClick: () -> Unit) {
    val label = stringResource(R.string.vehicle_edit)
    val button = Modifier.semantics { contentDescription = label }
    // Not clipped to the circle, as the pencil sticks out of it and is what one aims at.
    val ripple = ripple(bounded = false, radius = 28.dp)
    Box(button.clickable(interactionSource = null, indication = ripple, role = Role.Button, onClick = onClick)) {
        PinBadge(look, size = 56.dp, isFaded = isFaded)
        val colors = MaterialTheme.colorScheme
        Box(
            Modifier.align(Alignment.BottomEnd).size(22.dp).background(colors.surface, CircleShape).padding(2.dp)
                .background(colors.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = null, Modifier.size(12.dp), tint = colors.onPrimary)
        }
    }
}

/**
 * The name, number plate, logo, colour and picture of the vehicle at a pin, below its icon as it is now. Every choice counts at once, so
 * [onClose] only puts this away.
 */
@Composable
internal fun VehicleEditor(edits: VehicleEdits, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.vehicle_done)) } },
        icon = { PinBadge(edits.state.look, size = 56.dp) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Name(edits.state.name, edits.onRename, Modifier.fillMaxWidth())
                Plate(edits.state.plate, edits.onPlate, Modifier.fillMaxWidth())
                Pictures(edits)
                Icons(edits.state.look, edits.onIcon)
                Colors(edits.state.look, edits.onColor)
            }
        },
    )
}

/** The [name] and the number [plate] of a vehicle next to each other, each given its part of the width. */
@Composable
internal fun NameAndPlate(name: @Composable (Modifier) -> Unit, plate: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        name(Modifier.weight(NAME_WEIGHT))
        plate(Modifier.weight(PLATE_WEIGHT))
    }
}

private const val NAME_WEIGHT = 0.55f
private const val PLATE_WEIGHT = 0.45f

@Composable
private fun Name(name: String, onRename: (String) -> Unit, modifier: Modifier) {
    var typed by rememberTyped(name)
    OutlinedTextField(
        value = typed,
        onValueChange = {
            typed = it
            onRename(it)
        },
        modifier = modifier,
        label = { Text(stringResource(R.string.vehicle_name)) },
        singleLine = true,
    )
}

@Composable
private fun Plate(plate: String, onPlate: (String) -> Unit, modifier: Modifier) {
    var typed by rememberTyped(plate)
    val onChange = { text: String ->
        typed = text
        onPlate(text)
    }
    PlateField(typed, onChange, modifier)
}

/** What is typed is kept here: what is [stored] comes back later, and without the space one has just typed. */
@Composable
private fun rememberTyped(stored: String): MutableState<String> = rememberSaveable { mutableStateOf(stored) }

@Composable
internal fun PlateField(plate: String, onPlate: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = plate,
        onValueChange = onPlate,
        modifier = modifier,
        label = { Text(stringResource(R.string.vehicle_plate), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
        singleLine = true,
    )
}

@Composable
private fun Pictures(edits: VehicleEdits) {
    Text(stringResource(R.string.vehicle_picture), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PictureButton(R.drawable.ic_photo_library, R.string.vehicle_picture_choose, edits.picker.choose)
        PictureButton(R.drawable.ic_photo_camera, R.string.vehicle_picture_take, edits.picker.take)
        if (edits.state.look.picture != null) {
            PictureButton(R.drawable.ic_delete, R.string.vehicle_picture_remove, edits.onRemovePicture)
        }
    }
    if (edits.state.isPictureRefused) Text(stringResource(R.string.vehicle_picture_refused), color = MaterialTheme.colorScheme.error)
}

/** An icon for something to do with a picture or photo; [label] is for a screen reader. */
@Composable
internal fun PictureButton(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    FilledTonalIconButton(onClick, Modifier.size(48.dp)) { Icon(painterResource(icon), stringResource(label)) }
}

@Composable
private fun Icons(look: PinLook, onIcon: (PinIcon) -> Unit) {
    Text(stringResource(R.string.vehicle_icon), style = MaterialTheme.typography.titleMedium)
    IconChoices(look, onIcon)
}

/** Every logo, with a ring around that of the [look]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IconChoices(look: PinLook, onIcon: (PinIcon) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PinIcon.entries.forEach { icon ->
            Choice(iconText(icon), isChosen = look.picture == null && icon == look.icon, onChoose = { onIcon(icon) }) {
                Icon(painterResource(icon.drawable), contentDescription = null, Modifier.size(28.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Colors(look: PinLook, onColor: (PinColor) -> Unit) {
    Text(stringResource(R.string.vehicle_color), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PinColor.entries.forEach { color ->
            val label = stringByName(settingOptionStringName(SettingKeys.PINS_VEHICLE_COLOR.name, color.option))
            Choice(label, isChosen = color == look.color, onChoose = { onColor(color) }) {
                Box(Modifier.size(32.dp).background(Color(color.argb), CircleShape))
            }
        }
    }
}

/** What the [icon] shows, such as "Van". */
@Composable
internal fun iconText(icon: PinIcon): String = LocalContext.current.iconText(icon)

internal fun Context.iconText(icon: PinIcon): String =
    stringByName(settingOptionStringName(SettingKeys.PINS_VEHICLE_ICON.name, icon.option))

/** One option, with a ring around the chosen one. */
@Composable
private fun Choice(label: String, isChosen: Boolean, onChoose: () -> Unit, content: @Composable () -> Unit) {
    val ring = if (isChosen) MaterialTheme.colorScheme.primary else Color.Transparent
    Box(
        Modifier.size(48.dp).clip(CircleShape).border(3.dp, ring, CircleShape)
            .selectable(isChosen, role = Role.RadioButton, onClick = onChoose).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}
