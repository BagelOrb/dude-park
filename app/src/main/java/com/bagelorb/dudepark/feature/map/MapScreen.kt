package com.bagelorb.dudepark.feature.map

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.core.labels.ui.EditSnackbar
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.feature.map.maplibre.FocusRequest
import com.bagelorb.dudepark.feature.map.maplibre.MapCameraEffects
import com.bagelorb.dudepark.feature.map.maplibre.MapGestures
import com.bagelorb.dudepark.feature.map.maplibre.MapHostEffects
import com.bagelorb.dudepark.feature.map.maplibre.MapHostView
import com.bagelorb.dudepark.feature.map.maplibre.MapInsets
import com.bagelorb.dudepark.feature.map.maplibre.MapLayerEffects
import com.bagelorb.dudepark.feature.map.maplibre.MapStates
import com.bagelorb.dudepark.feature.map.maplibre.Tap
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapHost
import com.bagelorb.dudepark.feature.map.maplibre.zoomToSelection
import java.time.Instant

/** The map screen: the map with its overlays (with a selection, the action sheet among them) and the control bar under it. */
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    modifier: Modifier = Modifier,
    focus: MapFocus? = null,
    onFocusShown: () -> Unit = {},
    onShowInTimeline: () -> Unit = {},
) {
    val states = MapStates(
        viewModel.uiState.collectAsStateWithLifecycle(),
        viewModel.controls.collectAsStateWithLifecycle(),
        viewModel.mapRequest.collectAsStateWithLifecycle(),
    )
    val state by states.ui
    val controls by states.controls
    val features = state.features
    val selection = controls.selection
    val currentFeatures by rememberUpdatedState(features)
    val host = rememberMapHost()
    val screen = remember { MapScreenState() }
    val cover = screen.sheetCover()
    val bottomPadding = cameraBottomPadding(sheetOpen = selection != null, cover)

    // The order of the effects below matters: see [MapCameraEffects].
    MapHostEffects(host, screen.gestures(viewModel) { currentFeatures })
    val insets = MapInsets(cover, bottomPadding) { screen.topCardsBottom }
    val range = features?.points?.let(::scrubberRange)
    val cursor = controls.playheadMillis?.let { time -> features?.points?.let { cursorAt(it, time) } }
    MapCameraEffects(host, viewModel, states, insets, screen.lastTap, FocusRequest(focus, onFocusShown), cursor)
    MapLayerEffects(host, states.ui, selection, cursor)
    PlaybackTicker(controls.playing, range?.second, viewModel::advance)

    val snackbar = remember { SnackbarHostState() }
    EditSnackbar(viewModel.editing.outcomes, snackbar, viewModel.editing::undo)

    val sheetActions = SheetActions(
        onClose = {
            viewModel.clearSelection()
            screen.tapped = null
        },
        onZoom = { selection?.let { zoomToSelection(host, viewModel, features, it, bottomPadding) } },
        onShowInTimeline = onShowInTimeline,
    )
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).onSizeChanged { screen.mapHeight = it.height }) {
            MapHostView(host, Modifier.fillMaxSize())
            MapOverlays(viewModel, state, controls, screen, snackbar, cover, sheetActions)
        }
        if (range != null) MapControlBar(viewModel, range, controls, state.tracking)
    }

    screen.inspection?.let { InspectDialog(it, onClose = { screen.inspection = null }) }
    if (screen.showFilters) FiltersDialog(viewModel, state, onDismiss = { screen.showFilters = false })
}

/** What the screen itself remembers, besides the view model's state. */
internal class MapScreenState {
    var tapped by mutableStateOf<MapPoint?>(null)
    var tappedMark by mutableStateOf<Long?>(null)
    var inspection by mutableStateOf<LocInspection?>(null)
    var showFilters by mutableStateOf(false)
    var lastTap by mutableStateOf<Tap?>(null)
    var topCardsBottom by mutableFloatStateOf(0f)
    var mapHeight by mutableIntStateOf(0)

    /** The action sheet's share of the map as measured; with a selection the camera centres above it. */
    @Composable
    fun sheetCover(): SheetCover = with(LocalDensity.current) {
        sheetCover(mapHeight.toFloat(), SHEET_MAX_HEIGHT.toPx(), SHEET_BOTTOM_GAP.toPx(), SHEET_MIN_HEIGHT.toPx())
    }

    fun gestures(viewModel: MapViewModel, features: () -> MapFeatures?) = MapGestures(
        features = features,
        onTap = { hit, place ->
            tappedMark = hit.mark
            tapped = hit.point
            if (hit.selection != null) viewModel.select(hit.selection) else viewModel.clearSelection()
            // Cards and the sheet are about to open: once they are laid out, the tapped place is moved clear of them.
            if (hit.selection != null) lastTap = Tap(place)
        },
        onDragStart = {
            tapped = null
            viewModel.onUserPan() // following would move the track under the finger
        },
        onDragSelect = viewModel::select,
        onPan = viewModel::onUserPan,
    )
}

@Composable
private fun MapControlBar(viewModel: MapViewModel, range: Pair<Long, Long>, controls: MapControls, tracking: Boolean) {
    ControlBar(
        range.first, range.second, controls, tracking,
        timeText = { TIME_FORMAT.format(Instant.ofEpochMilli(it)) },
        actions = ControlActions(
            onTogglePlay = { viewModel.togglePlay(range.first, range.second) },
            onSpeed = viewModel::setSpeed,
            onFollow = viewModel::follow,
            onNavigate = { target, forward -> viewModel.navigate(target, forward) },
            onPlayhead = viewModel::movePlayhead,
            onSelect = viewModel::select,
        ),
    )
}

@Composable
private fun FiltersDialog(viewModel: MapViewModel, state: MapUiState, onDismiss: () -> Unit) {
    val actions = FilterActions(
        onTimeFilterChange = viewModel::setTimeFilter,
        onHideInaccurateChange = viewModel::setHideInaccurate,
        onMergeStationaryChange = viewModel::setMergeStationary,
        onLayerChange = viewModel::setLayer,
        onDetectionChange = viewModel::setDetection,
        onResetDetection = viewModel::resetDetection,
    )
    FiltersSheet(state.filters, state.layers, state.settings, viewModel::today, actions, onDismiss = onDismiss)
}

private val SHEET_MAX_HEIGHT = 240.dp

/** On a short map the gap under the sheet shrinks before the sheet gets lower than this. */
private val SHEET_MIN_HEIGHT = 120.dp

/** Where there is room, the sheet stops above the logo and attribution button, which must stay visible. */
private val SHEET_BOTTOM_GAP = 48.dp
