package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.labels.ui.SelectionActionSheet
import com.bagelorb.dudepark.core.labels.ui.selectionTitle
import com.bagelorb.dudepark.core.labels.ui.sheetCallbacks
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.ui.timeFilterShortLabel
import java.time.Instant

/** Everything over the map besides the map's own ornaments. */
@Composable
internal fun BoxWithConstraintsScope.MapOverlays(
    viewModel: MapViewModel,
    state: MapUiState,
    controls: MapControls,
    screen: MapScreenState,
    snackbar: SnackbarHostState,
    cover: SheetCover,
    sheetActions: SheetActions,
) {
    if (state.features?.points?.isEmpty() == true) EmptyMapCard(state.logIsEmpty, Modifier.align(Alignment.Center))
    val selection = controls.selection
    val points = state.features?.points
    // The tap card follows the selection, so it survives whatever the selection does.
    val tapped = remember(points, selection) { selectedPoint(points.orEmpty(), selection) }
    TopCards(
        state,
        tapped,
        shownMark(state.parkingMarks, screen.tappedMark, state.window?.log),
        TopCardActions(
            onFilters = { screen.showFilters = true },
            onInspect = { screen.inspection = viewModel.inspect(it) },
            onDeleteMark = {
                viewModel.editing.deleteParkingMark(it)
                screen.tappedMark = null
            },
            onCloseMark = { screen.tappedMark = null },
        ),
        Modifier.align(Alignment.TopStart),
        onBottomChanged = { screen.topCardsBottom = it },
    )
    // Bottom left, above the attribution (which sits 8 dp from the bottom of the map); the action sheet takes its place.
    if (selection == null) {
        LegendOverlay(
            expanded = state.filters.showLegend,
            onToggle = { viewModel.setShowLegend(!state.filters.showLegend) },
            mapHeight = maxHeight,
            layers = state.layers,
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }
    SheetOverlay(snackbar, Modifier.align(Alignment.BottomCenter)) {
        if (selection != null) {
            val size = with(LocalDensity.current) {
                Modifier.padding(bottom = cover.gap.toDp()).heightIn(max = cover.sheetHeight.toDp())
            }
            MapSelectionSheet(viewModel, state, selection, controls.playheadMillis, sheetActions, size)
        }
    }
}

/** Shown when the window has no locs. */
@Composable
private fun EmptyMapCard(logIsEmpty: Boolean, modifier: Modifier = Modifier) {
    Card(modifier.padding(16.dp)) {
        val text = stringResource(if (logIsEmpty) R.string.map_empty else R.string.map_empty_range)
        Text(text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
    }
}

/** What the cards at the top of the map do. */
private class TopCardActions(
    val onFilters: () -> Unit,
    val onInspect: (MapPoint) -> Unit,
    val onDeleteMark: (ParkingMark) -> Unit,
    val onCloseMark: () -> Unit,
)

/**
 * Filters button, agreement card, tap card and parking card share one column at the top, so they never overlap; the end padding
 * keeps the compass free. [onBottomChanged] gets how far down the column reaches, in pixels.
 */
@Composable
private fun TopCards(
    state: MapUiState,
    tapped: MapPoint?,
    tappedMark: ParkingMark?,
    actions: TopCardActions,
    modifier: Modifier = Modifier,
    onBottomChanged: (Float) -> Unit,
) {
    Column(
        modifier.safeDrawingPadding().padding(start = 16.dp, top = 16.dp, end = 72.dp).fillMaxWidth()
            .onGloballyPositioned { onBottomChanged(it.positionInParent().y + it.size.height) },
    ) {
        Row(Modifier.fillMaxWidth()) {
            FilledTonalButton(onClick = actions.onFilters) {
                Text(stringResource(R.string.map_filters, timeFilterShortLabel(state.filters.time)))
            }
            Spacer(Modifier.weight(1f))
            state.agreement?.let { AgreementCard(it) }
        }
        tapped?.let { point -> TapCard(point, { actions.onInspect(point) }, Modifier.padding(top = 8.dp).fillMaxWidth()) }
        tappedMark?.let { mark ->
            ParkingCard(
                mark, TIME_FORMAT.format(Instant.ofEpochMilli(mark.timeMillis)), state.readOnly,
                onDelete = { actions.onDeleteMark(mark) },
                onClose = actions.onCloseMark,
                Modifier.padding(top = 8.dp).fillMaxWidth(),
            )
        }
    }
}

/** The legend, in the bottom left of a map [mapHeight] high. */
@Composable
private fun LegendOverlay(expanded: Boolean, onToggle: () -> Unit, mapHeight: Dp, layers: MapLayers, modifier: Modifier = Modifier) {
    MapLegend(
        expanded = expanded,
        onToggle = onToggle,
        // The height is capped so that, on a short screen, it stops below the room the top column may take, and scrolls instead.
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
            .padding(start = 16.dp, bottom = LEGEND_BOTTOM_MARGIN)
            .heightIn(max = (mapHeight - LEGEND_BOTTOM_MARGIN - TOP_COLUMN_RESERVE).coerceAtLeast(LEGEND_MIN_HEIGHT)),
        layers = layers,
    )
}

/**
 * The snackbar with the action [sheet] under it. Over the map, not under it: the map must keep its size, or a drag that opens
 * the sheet would select the wrong places.
 */
@Composable
private fun SheetOverlay(snackbar: SnackbarHostState, modifier: Modifier = Modifier, sheet: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        SnackbarHost(snackbar)
        sheet()
    }
}

/** What the screen does for the action sheet, besides the edits. */
class SheetActions(val onClose: () -> Unit, val onZoom: () -> Unit, val onShowInTimeline: () -> Unit)

/** The action sheet of [selection]. */
@Composable
private fun MapSelectionSheet(
    viewModel: MapViewModel,
    state: MapUiState,
    selection: Selection,
    playheadMillis: Long?,
    actions: SheetActions,
    modifier: Modifier = Modifier,
) {
    SelectionActionSheet(
        title = selectionTitle(selection),
        actions = viewModel.actionsFor(selection, state, playheadMillis),
        callbacks = sheetCallbacks(
            viewModel.editing,
            onClose = actions.onClose,
            onZoom = actions.onZoom,
            onShowInTimeline = actions.onShowInTimeline,
        ),
        modifier = modifier,
        selectionKey = selection,
    )
}

/** The legend sits above the logo and attribution button (about 48 dp high, 8 dp from the bottom). */
private val LEGEND_BOTTOM_MARGIN = 64.dp

/** The room kept for the top column: status bar, Filters button and a tap card. The legend scrolls inside what is left. */
private val TOP_COLUMN_RESERVE = 280.dp
private val LEGEND_MIN_HEIGHT = 40.dp
