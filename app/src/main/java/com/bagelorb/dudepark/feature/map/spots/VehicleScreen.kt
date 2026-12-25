package com.bagelorb.dudepark.feature.map.spots

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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

/** What can be chosen for a vehicle. */
class VehicleChoices(
    val onRename: (String) -> Unit,
    val onIcon: (PinIcon) -> Unit,
    val onColor: (PinColor) -> Unit,
    val onRemovePicture: () -> Unit,
    val picker: PicturePicker,
)

/** The name, logo, colour and picture of the vehicle at a pin. */
@Composable
fun VehicleScreen(viewModel: VehicleViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val picker = rememberPicturePicker(viewModel::usePicture)
    val choices = VehicleChoices(viewModel::rename, viewModel::chooseIcon, viewModel::chooseColor, viewModel::removePicture, picker)
    VehicleContent(state, choices, modifier)
}

@Composable
internal fun VehicleContent(state: VehicleUiState, choices: VehicleChoices, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            VehicleUiState.Loading -> Unit
            VehicleUiState.Gone -> Text(stringResource(R.string.vehicle_gone))
            is VehicleUiState.Shown -> {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    PinBadge(state.look, size = 72.dp)
                    Name(state.name, choices.onRename)
                }
                Text(stringResource(R.string.vehicle_about), style = MaterialTheme.typography.bodyMedium)
                Pictures(state, choices)
                Icons(state.look, choices.onIcon)
                Colors(state.look, choices.onColor)
            }
        }
    }
}

@Composable
private fun Name(name: String, onRename: (String) -> Unit) {
    // What is typed is kept here: the stored name comes back later, and without the space one has just typed.
    var typed by rememberSaveable { mutableStateOf(name) }
    OutlinedTextField(
        value = typed,
        onValueChange = {
            typed = it
            onRename(it)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.vehicle_name)) },
        singleLine = true,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pictures(state: VehicleUiState.Shown, choices: VehicleChoices) {
    Text(stringResource(R.string.vehicle_picture), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = choices.picker.choose) { Text(stringResource(R.string.vehicle_picture_choose)) }
        TextButton(onClick = choices.picker.take) { Text(stringResource(R.string.vehicle_picture_take)) }
        if (state.look.picture != null) {
            TextButton(onClick = choices.onRemovePicture) { Text(stringResource(R.string.vehicle_picture_remove)) }
        }
    }
    if (state.isPictureRefused) Text(stringResource(R.string.vehicle_picture_refused), color = MaterialTheme.colorScheme.error)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Icons(look: PinLook, onIcon: (PinIcon) -> Unit) {
    Text(stringResource(R.string.vehicle_icon), style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PinIcon.entries.forEach { icon ->
            val label = stringByName(settingOptionStringName(SettingKeys.PINS_VEHICLE_ICON.name, icon.option))
            Choice(label, isChosen = look.picture == null && icon == look.icon, onChoose = { onIcon(icon) }) {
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
