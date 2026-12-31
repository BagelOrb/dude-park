package com.bagelorb.dudepark.feature.map.parkings

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.ui.ActivityColors
import com.bagelorb.dudepark.core.ui.PinBadge
import com.bagelorb.dudepark.core.ui.PinLook
import com.bagelorb.dudepark.domain.history.HistoryEntry
import com.bagelorb.dudepark.domain.history.HistoryItem
import com.bagelorb.dudepark.domain.history.OfVehicle

/** What the history is of, and the list of it. */
@Composable
internal fun HistoryCard(state: HistoryUiState, list: LazyListState, actions: HistoryActions, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), shadowElevation = 4.dp) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                VehicleFilter(state, actions.onShow)
                Spacer(Modifier.weight(1f))
                AlsoShown(state, actions.onToggle)
            }
            LazyColumn(Modifier.fillMaxSize(), list) {
                items(state.entries, key = { it.item.key }) { entry ->
                    EntryRow(entry, state, isSelected = entry.item.key == state.filter.kept, actions)
                }
                // Without a key, or the list would stay with it when the first trips come in above it.
                if (state.isLoading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                } else if (state.entries.isEmpty()) {
                    item { Text(stringResource(R.string.history_empty), Modifier.padding(16.dp)) }
                }
            }
        }
    }
}

/** Which vehicle it is about; a list to choose another, or all, from. */
@Composable
private fun VehicleFilter(state: HistoryUiState, onShow: (OfVehicle) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val vehicle = state.vehicle
    val label = when (state.filter.of) {
        OfVehicle.Any -> stringResource(R.string.history_all)
        OfVehicle.None -> stringResource(R.string.history_unassigned)
        is OfVehicle.One -> vehicle?.let { nameText(it, it.transport) }.orEmpty()
    }
    Box {
        FilterChip(
            selected = state.filter.of != OfVehicle.Any,
            onClick = { isOpen = true },
            label = { ChipText(label) },
            leadingIcon = vehicle?.look(state.looks)?.let { look -> { PinBadge(look, size = 24.dp) } },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            VehicleChoices(state) {
                isOpen = false
                onShow(it)
            }
        }
    }
}

@Composable
internal fun VehicleChoices(state: HistoryUiState, onShow: (OfVehicle) -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(R.string.history_all)) }, onClick = { onShow(OfVehicle.Any) })
    state.vehicles.forEach { vehicle ->
        DropdownMenuItem(
            text = { Text(nameText(vehicle, vehicle.transport)) },
            onClick = { onShow(OfVehicle.One(vehicle.id)) },
            leadingIcon = vehicle.look(state.looks)?.let { look -> { PinBadge(look, size = 24.dp, isFaded = vehicle.isFormer) } },
        )
    }
    DropdownMenuItem(text = { Text(stringResource(R.string.history_unassigned)) }, onClick = { onShow(OfVehicle.None) })
}

/** What is there besides trips. */
@Composable
private fun AlsoShown(state: HistoryUiState, onToggle: (ActivityClass) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            val tint = if (state.filter.also.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
            Icon(painterResource(R.drawable.ic_filter_list), stringResource(R.string.history_filter), tint = tint)
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) { AlsoChoices(state, onToggle) }
    }
}

@Composable
internal fun AlsoChoices(state: HistoryUiState, onToggle: (ActivityClass) -> Unit) {
    listOf(ActivityClass.ON_FOOT, ActivityClass.STILL).forEach { activityClass ->
        DropdownMenuItem(
            text = { Text(classText(activityClass)) },
            onClick = { onToggle(activityClass) },
            leadingIcon = { Checkbox(checked = activityClass in state.filter.also, onCheckedChange = null) },
        )
    }
}

/** When it was, with what and how far; the selected one can be given to another vehicle there. */
@Composable
private fun EntryRow(entry: HistoryEntry, state: HistoryUiState, isSelected: Boolean, actions: HistoryActions) {
    val item = entry.item
    val background = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
    Column(Modifier.background(background)) {
        ListItem(
            headlineContent = { Text(whenText(item)) },
            supportingContent = { Text(whatText(entry)) },
            leadingContent = {
                val look = entry.look(state.looks)
                if (look != null) PinBadge(look) else ClassDot(item.activityClass)
            },
            modifier = Modifier.clickable { actions.onSelect(item.key) },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        )
        val trip = item.trip
        if (isSelected && trip != null) {
            // Which vehicle one is on the way with, is not known before the trip has ended.
            if (trip.ended) AssignChips(entry, trip.transport, state, actions.onAssign)
            entry.pin?.let { pin ->
                TextButton(onClick = { actions.onParking(pin.id) }, Modifier.padding(start = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_pin_parking), contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.parking_details_title))
                }
            }
        }
    }
}

/** Every vehicle that the trip can have been with, the one it was with chosen. */
@Composable
private fun AssignChips(entry: HistoryEntry, transport: Transport, state: HistoryUiState, onAssign: (Vehicle?) -> Unit) {
    val current = entry.vehicle
    val choices = state.vehicles.filter { it.transport == transport && (it.isTracked || it.id == current?.id) }
    // The chip above the list looks the same, but only chooses what is listed.
    Text(stringResource(R.string.history_choose), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp)) {
        choices.forEach { vehicle ->
            val isCurrent = vehicle.id == current?.id
            FilterChip(
                selected = isCurrent,
                onClick = { if (!isCurrent) onAssign(vehicle) },
                label = { ChipText(nameText(vehicle, transport)) },
                leadingIcon = { vehicle.look(state.looks)?.let { PinBadge(it, size = 24.dp) } },
            )
        }
        FilterChip(
            selected = current == null,
            onClick = { if (current != null) onAssign(null) },
            label = { Text(stringResource(R.string.history_unassigned)) },
        )
    }
}

/** Cut off, so that a chip with a long name leaves the next one in view. */
@Composable
private fun ChipText(text: String) = Text(text, Modifier.widthIn(max = NAME_MAX), overflow = TextOverflow.Ellipsis, maxLines = 1)

@Composable
private fun ClassDot(activityClass: ActivityClass) {
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(16.dp).background(Color(ActivityColors.fill(activityClass, dark = false)), CircleShape))
    }
}

private val NAME_MAX = 160.dp

private fun Vehicle.look(looks: Map<Transport, PinLook>): PinLook? = looks[transport]?.of(this)

@Composable
private fun classText(activityClass: ActivityClass): String =
    stringResource(if (activityClass == ActivityClass.STILL) R.string.history_still else R.string.history_walking)

/** What it was with, or what else it was, and how far that went. */
@Composable
private fun whatText(entry: HistoryEntry): String {
    val item = entry.item
    val what = when {
        item.trip == null -> classText(item.activityClass)
        else -> entry.vehicle?.let { nameText(it, it.transport) } ?: stringResource(R.string.history_unassigned)
    }
    return if (item.activityClass == ActivityClass.STILL) what else stringResource(R.string.history_on, what, metersText(item.meters))
}

@Composable
private fun whenText(item: HistoryItem): String = LocalContext.current.whenText(item)

/** "Tue, 30 Dec, 14:05 – 14:32". */
private fun Context.whenText(item: HistoryItem): String {
    val flags = DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL
    return DateUtils.formatDateRange(this, item.startMillis, item.endMillis, flags)
}
