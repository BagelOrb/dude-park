package com.bagelorb.dudepark.feature.timeline

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import com.bagelorb.dudepark.core.labels.ui.EditSnackbar
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.ui.label
import kotlinx.coroutines.delay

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
    EditSnackbar(viewModel.editing.outcomes, snackbar, viewModel.editing::undo)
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
    val actions = rememberCanvasActions(viewModel, onTapped = { tapped = it }, onCursorAt = { cursor = it })
    BoxWithConstraints(modifier.fillMaxSize().safeDrawingPadding()) {
        val headerMax = with(LocalDensity.current) { headerMaxHeight(constraints.maxHeight.toFloat(), MIN_CANVAS_HEIGHT.toPx()).toDp() }
        Column(Modifier.fillMaxSize()) {
            TimelineHeader(state, viewModel, dark, Modifier.heightIn(max = headerMax))
            LaneHeadings()
            LanesWithCards(state, actions, cursor, dark, Modifier.fillMaxWidth().weight(1f)) { heightPx ->
                SnackbarHost(snackbar)
                val selection = state.selection
                if (selection != null) {
                    val sheetHeight = with(LocalDensity.current) { Modifier.heightIn(max = (heightPx() * SHEET_SHARE).toDp()) }
                    SelectionSheet(state, selection, viewModel, onShowSelectionOnMap, sheetHeight)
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

/** What the Canvas's gestures do; [onTapped] and [onCursorAt] set the tapped card and the cursor shown over it. */
@Composable
private fun rememberCanvasActions(viewModel: TimelineViewModel, onTapped: (TimelineHit?) -> Unit, onCursorAt: (Long?) -> Unit) =
    remember(viewModel) {
        CanvasActions(
            onGesture = viewModel::setGesture,
            onScroll = viewModel::scrollBy,
            onZoom = viewModel::zoomBy,
            onTap = { hit, label ->
                onTapped(if (label == null) hit else null)
                if (label != null) viewModel.select(selectionOf(label)) else viewModel.clearSelection()
                hit?.let { viewModel.movePlayhead(it.timeMillis) }
            },
            onCursor = {
                onCursorAt(it)
                it?.let(viewModel::movePlayhead)
            },
            onRangeSelected = { from, to ->
                onTapped(null)
                viewModel.select(Selection(from, to, SelectionKind.RANGE))
            },
            onResize = viewModel.editing::resize,
            onMoveBoundary = viewModel.editing::moveBoundary,
        )
    }

/** The Canvas, the cursor's readout over it and [cards] at its bottom edge, which gets the Canvas's height. */
@Composable
private fun LanesWithCards(
    state: TimelineUiState,
    actions: CanvasActions,
    cursor: Long?,
    dark: Boolean,
    modifier: Modifier = Modifier,
    cards: @Composable (heightPx: () -> Int) -> Unit,
) {
    var height by remember { mutableIntStateOf(0) }
    Box(modifier.onSizeChanged { height = it.height }) {
        val data = state.data
        if (data != null) {
            TimelineCanvas(state, data, dark, actions)
            if (data.bars.isEmpty() && data.marks.isEmpty() && state.labels.isEmpty()) {
                Card(Modifier.align(Alignment.Center).padding(16.dp)) {
                    Text(
                        stringResource(R.string.timeline_empty),
                        Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            cursor?.let { Readout(state, data, it, Modifier.align(Alignment.TopCenter).padding(8.dp)) }
        }
        // Over the Canvas, not beside it: a Canvas that resizes under a finger would shift the drag.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            cards { height }
        }
    }
}

private fun selectionOf(label: Label) = Selection(label.startMillis, label.endMillis, SelectionKind.RANGE)

private const val NOW_TICK_MILLIS = 60_000L
/** The lanes get at least this height where the screen has it; the header above them scrolls instead. */
private val MIN_CANVAS_HEIGHT = 240.dp
/** The share of the Canvas the action sheet may cover. */
private const val SHEET_SHARE = 0.45f
