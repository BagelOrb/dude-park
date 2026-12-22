package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.core.settings.settingStringName
import com.bagelorb.dudepark.core.ui.TimeRangeChips
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.stringByName
import java.time.LocalDate

/** What the Filters sheet can change. */
class FilterActions(
    val onTimeFilterChange: (TimeFilter) -> Unit,
    val onHideInaccurateChange: (Boolean) -> Unit,
    val onMergeStationaryChange: (Boolean) -> Unit,
    val onLayerChange: (MapLayer, Boolean) -> Unit,
    /** A detection slider was released. */
    val onDetectionChange: (slider: DetectionSlider, position: Float) -> Unit,
    val onResetDetection: () -> Unit,
)

/** The Filters bottom sheet of explore mode: the time range, the filters, the layers and, under *Advanced*, every detection setting. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FiltersSheet(
    filters: MapFilters,
    layers: MapLayers,
    settings: Settings?,
    today: () -> LocalDate,
    actions: FilterActions,
    onDismiss: () -> Unit,
) {
    var showAdvanced by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
            Text(stringResource(R.string.map_filters_title), style = MaterialTheme.typography.titleLarge)
            Heading(R.string.map_time_range_title)
            TimeRangeChips(filters.time, today, actions.onTimeFilterChange)
            SwitchRow(R.string.map_filter_hide_inaccurate, filters.hideInaccurate, actions.onHideInaccurateChange)
            SwitchRow(R.string.map_filter_merge_stationary, filters.mergeStationary, actions.onMergeStationaryChange)
            Heading(R.string.map_layers_title)
            SwitchRow(R.string.map_layer_labels, MapLayer.LABELS in layers) { actions.onLayerChange(MapLayer.LABELS, it) }
            SwitchRow(R.string.map_layer_detection, MapLayer.DETECTION in layers) { actions.onLayerChange(MapLayer.DETECTION, it) }
            SwitchRow(R.string.map_layer_disagreement, MapLayer.DISAGREEMENT in layers) { actions.onLayerChange(MapLayer.DISAGREEMENT, it) }
            SwitchRow(R.string.map_layer_parking, MapLayer.PARKING in layers) { actions.onLayerChange(MapLayer.PARKING, it) }
            SwitchRow(R.string.map_layer_segments, MapLayer.SEGMENTS in layers) { actions.onLayerChange(MapLayer.SEGMENTS, it) }
            TextButton(onClick = { showAdvanced = !showAdvanced }) {
                Text(stringResource(R.string.map_filter_advanced) + if (showAdvanced) " ▲" else " ▼")
            }
            if (showAdvanced && settings != null) {
                detectionSliders(settings.spec).forEach { slider ->
                    SliderRow(slider, settings.value(slider.def.key), actions.onDetectionChange)
                }
                TextButton(onClick = actions.onResetDetection) { Text(stringResource(R.string.map_reset_detection)) }
            }
        }
    }
}

/** One detection setting: its value follows the finger, and is stored (so the map recomputes) on release. */
@Composable
private fun SliderRow(slider: DetectionSlider, stored: Any?, onChange: (DetectionSlider, Float) -> Unit) {
    val value = (stored as Number).toDouble()
    var position by remember(value) { mutableFloatStateOf(slider.position(value)) }
    var dragging by remember(value) { mutableStateOf(false) }
    val number = if (dragging) formatNumber((slider.value(position) as Number).toDouble()) else formatNumber(value)
    val shown = slider.def.unit?.let { stringResource(R.string.settings_value_with_unit, number, it) } ?: number
    Column(Modifier.padding(top = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text(stringByName(settingStringName(slider.def.key, "title")), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(shown, style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = position,
            onValueChange = {
                dragging = true
                position = it
            },
            onValueChangeFinished = { onChange(slider, position) },
        )
    }
}

@Composable
private fun Heading(title: Int) {
    Text(stringResource(title), Modifier.padding(top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun SwitchRow(label: Int, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
