package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import com.bagelorb.dudepark.core.labels.ui.EditSnackbar
import com.bagelorb.dudepark.core.labels.ui.SelectionActionSheet
import com.bagelorb.dudepark.core.labels.ui.SelectionSheetCallbacks
import com.bagelorb.dudepark.core.labels.ui.selectionTitle
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.ActivityLegend
import com.bagelorb.dudepark.core.ui.TimeRangeChips
import com.bagelorb.dudepark.core.ui.confidenceTexts
import com.bagelorb.dudepark.core.ui.formatNumber
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.mostLikelyText
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Detected
import com.bagelorb.dudepark.domain.labels.MergeDirection
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/**
 * The Timeline tab: wires [TimelineViewModel] to [TimelineContent]; [onShowOnMap] opens the Map tab on a tapped place,
 * [onShowSelectionOnMap] on the shared selection.
 */
@Composable
fun TimelineScreen(
    viewModel: TimelineViewModel,
    onShowOnMap: (MapFocus) -> Unit,
    onShowSelectionOnMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    EditSnackbar(viewModel.edits, snackbar, viewModel::undo)
    // "Now" at the top moves once a minute while the tab is on screen.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                viewModel.tick()
                delay(NOW_TICK_MILLIS)
            }
        }
    }
    TimelineContent(state, viewModel, snackbar, onShowOnMap, onShowSelectionOnMap, modifier)
}

/** The range chips, legend, day header and navigation on top, the lane headings, and the Canvas with the cards over it. */
@Composable
private fun TimelineContent(
    state: TimelineUiState,
    viewModel: TimelineViewModel,
    snackbar: SnackbarHostState,
    onShowOnMap: (MapFocus) -> Unit,
    onShowSelectionOnMap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    var tapped by remember { mutableStateOf<TimelineHit?>(null) }
    var cursor by remember { mutableStateOf<Long?>(null) }
    var height by remember { mutableIntStateOf(0) }
    val actions = remember(viewModel) {
        CanvasActions(
            onGesture = viewModel::setGesture,
            onScroll = viewModel::scrollBy,
            onZoom = viewModel::zoomBy,
            onTap = { hit, label ->
                tapped = if (label == null) hit else null
                if (label != null) viewModel.select(selectionOf(label)) else viewModel.clearSelection()
                hit?.let { viewModel.movePlayhead(it.timeMillis) }
            },
            onCursor = {
                cursor = it
                it?.let(viewModel::movePlayhead)
            },
            onRangeSelected = { from, to ->
                tapped = null
                viewModel.select(Selection(from, to, SelectionKind.RANGE))
            },
            onResize = viewModel::resize,
            onMoveBoundary = viewModel::moveBoundary,
        )
    }
    val navigation = remember(viewModel) {
        NavigationActions(
            viewModel::goToNow, viewModel::previousDay, viewModel::nextDay, viewModel::goToDay, viewModel::setSpan, viewModel::jumpToDisagreement,
        )
    }
    BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()) {
        val headerMax = with(LocalDensity.current) { headerMaxHeight(constraints.maxHeight.toFloat(), MIN_CANVAS_HEIGHT.toPx()).toDp() }
        Column(Modifier.fillMaxSize()) {
            // Scrolls only on a short screen (landscape), so the lanes keep a usable height.
            Column(Modifier.heightIn(max = headerMax).verticalScroll(rememberScrollState())) {
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    TimeRangeChips(state.filter, viewModel::today, viewModel::setTimeFilter, Modifier.padding(horizontal = 16.dp))
                }
                ActivityLegend(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), dark = dark)
                if (!state.activityPermissionGranted) {
                    Text(
                        stringResource(R.string.home_activity_no_permission),
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                DayHeader(state.day, dark, Modifier.padding(horizontal = 16.dp))
                NavigationChips(state, viewModel::today, navigation)
            }
            LaneHeadings()
            Box(Modifier.fillMaxWidth().weight(1f).onSizeChanged { height = it.height }) {
                val data = state.data
                if (data != null) {
                    TimelineCanvas(state, data, dark, actions)
                    if (data.bars.isEmpty() && data.marks.isEmpty() && state.labels.isEmpty()) {
                        Card(Modifier.align(Alignment.Center).padding(16.dp)) {
                            Text(stringResource(R.string.timeline_empty), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    cursor?.let { Readout(state, data, it, Modifier.align(Alignment.TopCenter).padding(8.dp)) }
                }
                // Over the Canvas, not beside it: a Canvas that resizes under a finger would shift the drag.
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    SnackbarHost(snackbar)
                    val selection = state.selection
                    if (selection != null) {
                        SelectionActionSheet(
                            title = selectionTitle(selection),
                            actions = viewModel.actionsFor(state, selection),
                            callbacks = SelectionSheetCallbacks(
                                onAssign = viewModel::assign,
                                onSplit = viewModel::split,
                                onMergePrevious = { viewModel.merge(it, MergeDirection.PREVIOUS) },
                                onMergeNext = { viewModel.merge(it, MergeDirection.NEXT) },
                                onClearLabel = viewModel::clearLabel,
                                onParkingMark = viewModel::markParking,
                                onClose = viewModel::clearSelection,
                                onZoom = viewModel::zoomToSelection,
                                onShowOnMap = {
                                    viewModel.showOnMap()
                                    onShowSelectionOnMap()
                                },
                            ),
                            modifier = with(LocalDensity.current) { Modifier.heightIn(max = (height * SHEET_SHARE).toDp()) },
                            selectionKey = selection,
                        )
                    } else {
                        tapped?.let { hit ->
                            HitCard(
                                hit,
                                onShowOnMap = { focus, picked ->
                                    picked?.let {
                                        viewModel.select(it)
                                        tapped = null
                                    }
                                    onShowOnMap(focus)
                                },
                                onSelect = {
                                    viewModel.select(it)
                                    tapped = null
                                },
                                modifier = Modifier.padding(8.dp).fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun selectionOf(label: Label) = Selection(label.startMillis, label.endMillis, SelectionKind.RANGE)

/** The selection of a tapped loc or stop, with its place. */
private fun selectionOf(mark: TrackMark): Selection = when (val point = mark.point) {
    is TrackPoint.Single -> Selection(mark.startMillis, mark.endMillis, SelectionKind.LOC, point.fix.latitude, point.fix.longitude)
    is TrackPoint.Stationary -> Selection(mark.startMillis, mark.endMillis, SelectionKind.STOP, point.latitude, point.longitude)
}

/** The cursor's time and what is there: Google's estimate, the detected class, the label and the speed. */
@Composable
private fun Readout(state: TimelineUiState, data: TimelineData, timeMillis: Long, modifier: Modifier = Modifier) {
    val time = remember(state.zone) { DateTimeFormatter.ofLocalizedTime(FormatStyle.MEDIUM).withZone(state.zone) }
    val readout = cursorReadout(timeMillis, data.bars, data.spans, state.labels, data.speeds, data.maxGap.toMillis())
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(time.format(Instant.ofEpochMilli(readout.timeMillis)), style = MaterialTheme.typography.titleSmall)
            val estimate = readout.estimate?.mostLikelyText() ?: stringResource(R.string.timeline_nothing)
            Text(stringResource(R.string.timeline_readout_estimate, estimate), style = MaterialTheme.typography.bodySmall)
            val detected = when (val found = readout.detected) {
                null, Detected.NOT_COVERED -> stringResource(R.string.timeline_nothing)
                else -> stringResource(ActivityClass.valueOf(found.name).label())
            }
            Text(stringResource(R.string.timeline_readout_detected, detected), style = MaterialTheme.typography.bodySmall)
            val label = readout.label?.let { stringResource(ActivityClass.valueOf(it.labelClass.name).label()) } ?: stringResource(R.string.timeline_nothing)
            Text(stringResource(R.string.timeline_readout_label, label), style = MaterialTheme.typography.bodySmall)
            readout.metersPerSecond?.let {
                Text(
                    stringResource(R.string.timeline_readout_speed, formatNumber((it * KMH_PER_MPS * 10).roundToInt() / 10.0)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/** What the tap found: the time, Google's estimate there with every confidence, and the stop or loc; *Show on map* needs a stop or loc. */
@Composable
private fun HitCard(hit: TimelineHit, onShowOnMap: (MapFocus, Selection?) -> Unit, onSelect: (Selection) -> Unit, modifier: Modifier = Modifier) {
    val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            val mark = hit.mark
            val time = Instant.ofEpochMilli(mark?.startMillis ?: hit.timeMillis)
            Text(dateTime.format(time), style = MaterialTheme.typography.bodyLarge)
            if (hit.estimate == null && mark == null) {
                Text(stringResource(R.string.timeline_card_no_data), style = MaterialTheme.typography.bodyMedium)
            }
            hit.estimate?.let { estimate ->
                Text(stringResource(R.string.timeline_card_activity), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium)
                estimate.confidenceTexts().ifEmpty { listOf(stringResource(R.string.activity_class_unknown)) }.forEach {
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
            }
            mark?.let {
                when (val point = it.point) {
                    is TrackPoint.Single -> Text(stringResource(R.string.map_fix_time, dateTime.format(point.time)), style = MaterialTheme.typography.bodyMedium)
                    is TrackPoint.Stationary -> {
                        Text(
                            stringResource(R.string.map_period_time, dateTime.format(point.time), dateTime.format(point.endTime)),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(stringResource(R.string.map_period_fixes, point.fixCount), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(R.string.map_activity_class, stringResource(it.activityClass.label())), style = MaterialTheme.typography.bodyMedium)
            }
            val focus = hit.mapFocus()
            val selection = hit.mark?.let(::selectionOf)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { focus?.let { onShowOnMap(it, selection) } }, enabled = focus != null) {
                    Text(stringResource(R.string.timeline_show_on_map))
                }
                selection?.let { TextButton(onClick = { onSelect(it) }) { Text(stringResource(R.string.timeline_select)) } }
            }
        }
    }
}

private const val KMH_PER_MPS = 3.6f
private const val NOW_TICK_MILLIS = 60_000L
/** The lanes get at least this height where the screen has it; the header above them scrolls instead. */
private val MIN_CANVAS_HEIGHT = 240.dp
/** The share of the Canvas the action sheet may cover. */
private const val SHEET_SHARE = 0.45f
