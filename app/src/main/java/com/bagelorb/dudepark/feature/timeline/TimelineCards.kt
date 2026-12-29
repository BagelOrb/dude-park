package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.actions.ui.PeriodEditButtons
import com.bagelorb.dudepark.core.actions.ui.SelectionActionSheet
import com.bagelorb.dudepark.core.actions.ui.selectionTitle
import com.bagelorb.dudepark.core.actions.ui.sheetCallbacks
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.ui.confidenceTexts
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.mostLikelyText
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.PeriodEdits
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** The buttons that edit the shared [selection]. */
@Composable
internal fun SelectionSheet(
    state: TimelineUiState,
    selection: Selection,
    viewModel: TimelineViewModel,
    onShowOnMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SelectionActionSheet(
        title = selectionTitle(selection),
        actions = viewModel.actionsFor(state, selection),
        callbacks = sheetCallbacks(
            viewModel.editing,
            onClose = viewModel::clearSelection,
            onZoom = viewModel::zoomToSelection,
            onShowOnMap = {
                viewModel.showOnMap()
                onShowOnMap()
            },
        ),
        modifier = modifier,
    )
}

/** The selection of a tapped loc or stop, with its place. */
private fun selectionOf(mark: TrackMark): Selection = when (val point = mark.point) {
    is TrackPoint.Single -> Selection(
        mark.startMillis, mark.endMillis, SelectionKind.LOC, point.loc.latitude, point.loc.longitude,
        accuracyMeters = point.loc.accuracyMeters,
    )
    is TrackPoint.Stationary -> Selection(
        mark.startMillis, mark.endMillis, SelectionKind.STOP, point.latitude, point.longitude,
        accuracyMeters = point.accuracyMeters,
    )
}

/** The cursor's time and what is there: Google's estimate (no line without one), the detected class and the speed. */
@Composable
internal fun Readout(state: TimelineUiState, data: TimelineData, timeMillis: Long, modifier: Modifier = Modifier) {
    val time = remember(state.zone) { DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withZone(state.zone) }
    val readout = cursorReadout(timeMillis, data.estimates, data.periods, data.speeds, data.maxGap.toMillis(), state.nowMillis)
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(time.format(Instant.ofEpochMilli(readout.timeMillis)), style = MaterialTheme.typography.titleSmall)
            readout.estimate?.mostLikelyText()?.let {
                Text(stringResource(R.string.timeline_readout_estimate, it), style = MaterialTheme.typography.bodySmall)
            }
            val detected = when (val found = readout.detected) {
                null -> stringResource(R.string.timeline_nothing)
                else -> stringResource(found.label())
            }
            Text(stringResource(R.string.timeline_readout_detected, detected), style = MaterialTheme.typography.bodySmall)
            readout.metersPerSecond?.let {
                Text(
                    stringResource(R.string.timeline_readout_speed, formatNumber((it * KMH_PER_MPS * 10).roundToInt() / 10.0)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/**
 * What the tap found: the event, the time, Google's estimate there with every confidence, and the stop or loc;
 * *Show on map* needs a stop or loc, and [edits] are what can be done to the event. Where [modifier]
 * limits the height the texts scroll, so the buttons stay.
 */
@Composable
internal fun HitCard(
    hit: TimelineHit,
    onShowOnMap: (MapFocus, Selection?) -> Unit,
    onSelect: (Selection) -> Unit,
    modifier: Modifier = Modifier,
    edits: PeriodEdits? = null,
    onMerge: (ActivityPeriod, ActivityClass) -> Unit = { _, _ -> },
    onUndoMerges: (ActivityPeriod) -> Unit = {},
) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { HitTexts(hit) }
            val focus = hit.mapFocus()
            val selection = hit.mark?.let(::selectionOf)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { focus?.let { onShowOnMap(it, selection) } }, enabled = focus != null) {
                    Text(stringResource(R.string.timeline_show_on_map))
                }
                selection?.let { TextButton(onClick = { onSelect(it) }) { Text(stringResource(R.string.timeline_select)) } }
            }
            edits?.let { PeriodEditButtons(it, onMerge, onUndoMerges) }
        }
    }
}

/** The texts of the card, one under the other. */
@Composable
private fun HitTexts(hit: TimelineHit) {
    val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    val mark = hit.mark
    hit.event?.let {
        Text(stringResource(it.activityClass.label()), style = MaterialTheme.typography.titleMedium)
        val start = dateTime.format(Instant.ofEpochMilli(it.startMillis))
        val end = dateTime.format(Instant.ofEpochMilli(it.endMillis))
        Text("$start – $end", Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
    }
    val time = Instant.ofEpochMilli(mark?.startMillis ?: hit.timeMillis)
    Text(dateTime.format(time), style = MaterialTheme.typography.bodyLarge)
    val confidences = hit.estimate?.confidenceTexts().orEmpty()
    if (confidences.isEmpty() && mark == null && hit.event == null) {
        Text(stringResource(R.string.timeline_card_no_data), style = MaterialTheme.typography.bodyMedium)
    }
    if (confidences.isNotEmpty()) {
        Text(
            stringResource(R.string.timeline_card_activity),
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.labelMedium,
        )
        confidences.forEach {
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
    mark?.let {
        when (val point = it.point) {
            is TrackPoint.Single ->
                Text(
                    stringResource(R.string.map_loc_time, dateTime.format(point.time)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            is TrackPoint.Stationary -> {
                Text(
                    stringResource(R.string.map_period_time, dateTime.format(point.time), dateTime.format(point.endTime)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(stringResource(R.string.map_period_locs, point.locCount), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(
            stringResource(R.string.map_activity_class, stringResource(it.activityClass.label())),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private const val KMH_PER_MPS = 3.6f
