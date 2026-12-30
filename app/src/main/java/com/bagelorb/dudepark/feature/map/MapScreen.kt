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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.core.actions.ui.EditSnackbar
import com.bagelorb.dudepark.feature.map.maplibre.MapGestures
import com.bagelorb.dudepark.feature.map.maplibre.MapHostEffects
import com.bagelorb.dudepark.feature.map.maplibre.MapHostView
import com.bagelorb.dudepark.feature.map.maplibre.MapLayerEffects
import com.bagelorb.dudepark.feature.map.maplibre.ParkPinEffect
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapCameraDriver
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapHost
import com.bagelorb.dudepark.feature.map.parkings.MyLocationButton
import com.bagelorb.dudepark.feature.map.parkings.MyLocationViewModel
import java.time.Instant

/** The map screen: the map with its overlays (with a selection, the action sheet among them) and the control bar under it. */
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    myLocation: MyLocationViewModel,
    modifier: Modifier = Modifier,
    onShowInTimeline: () -> Unit = {},
) {
    val ui = viewModel.uiState.collectAsStateWithLifecycle()
    val state by ui
    val controls by viewModel.controls.collectAsStateWithLifecycle()
    val features = state.features
    val selection = controls.selection
    val overlays by viewModel.overlays.collectAsStateWithLifecycle()
    val currentFeatures by rememberUpdatedState(features.takeIf { overlays.rawData })
    val host = rememberMapHost()
    val screen = rememberSaveable(saver = MapScreenState.Saver) { MapScreenState() }
    val maxSheet = screen.maxSheetHeight()
    val bottomPadding = cameraBottomPadding(sheetOpen = selection != null, maxSheet)

    val coveredPx = if (selection != null) screen.sheetHeight else 0
    MapHostEffects(host, screen.gestures(viewModel, onMove = myLocation::stop) { currentFeatures }, ornamentsLift = coveredPx)
    val range = features?.points?.let(::scrubberRange)
    val input = viewModel.cameraInput(state, controls)
    val driver = rememberMapCameraDriver(host)
    CameraEffect(driver, viewModel.camera, input, bottomPadding, viewModel::requestHandled)
    TapShiftEffect(driver, screen.lastTap, maxSheet) { screen.topCardsBottom }
    MapLayerEffects(host, ui, overlays, selection, input.cursor)
    ParkPinEffect(host, overlays)
    PlaybackTicker(controls.playing, range?.second, viewModel::advance)

    val snackbar = remember { SnackbarHostState() }
    EditSnackbar(viewModel.editing.outcomes, snackbar, viewModel.editing::undo)

    val sheetActions = SheetActions(
        onClose = viewModel::clearSelection,
        onZoom = {
            myLocation.stop()
            viewModel.zoomToSelection()
        },
        onShowInTimeline = onShowInTimeline,
    )
    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).onSizeChanged { screen.mapHeight = it.height }) {
            MapHostView(host, Modifier.fillMaxSize())
            // Above the action sheet, but under the snackbar, so that its Undo stays free.
            val covered = with(LocalDensity.current) { coveredPx.toDp() }
            val corner = Modifier.align(Alignment.BottomEnd).padding(bottom = covered).padding(8.dp)
            MyLocationButton(myLocation, viewModel::showMyLocation, corner)
            NoStreetsIcon(host.basemap, Modifier.align(Alignment.BottomEnd).padding(bottom = covered))
            MapOverlays(viewModel, state, controls, screen, snackbar, maxSheet, sheetActions)
        }
        if (range != null && overlays.rawData) MapControlBar(viewModel, range, controls, state.tracking, onMove = myLocation::stop)
    }

    screen.inspection?.let { InspectDialog(it, onClose = { screen.inspection = null }) }
    if (screen.showFilters) {
        val actions = filterActions(viewModel, onMove = myLocation::stop)
        FiltersSheet(state.filters, state.layers, state.settings, viewModel::today, actions, onDismiss = { screen.showFilters = false })
    }
}

/** What the screen itself remembers, besides the view model's state. */
internal class MapScreenState(tappedMark: TappedMark? = null, showFilters: Boolean = false, tappedPin: Long? = null) {
    var tappedMark by mutableStateOf(tappedMark)

    /** The id of the park pin that was tapped; only the own log has pins. */
    var tappedPin by mutableStateOf(tappedPin)
    var inspection by mutableStateOf<LocInspection?>(null)
    var showFilters by mutableStateOf(showFilters)
    var lastTap by mutableStateOf<Tap?>(null)
    var topCardsBottom by mutableFloatStateOf(0f)
    var mapHeight by mutableIntStateOf(0)

    /** How high the action sheet was when it was last laid out: often lower than it may be. */
    var sheetHeight by mutableIntStateOf(0)

    /** How high the action sheet may be on the map as measured, in pixels; with a selection the camera centres above that. */
    @Composable
    fun maxSheetHeight(): Float = with(LocalDensity.current) { maxSheetHeight(mapHeight.toFloat(), SHEET_MAX_HEIGHT.toPx()) }

    /** The gestures on the map; [onMove] is called when one of them takes over the camera. */
    fun gestures(viewModel: MapViewModel, onMove: () -> Unit, features: () -> MapFeatures?): MapGestures {
        val onUserPan = {
            onMove()
            viewModel.onUserPan()
        }
        return MapGestures(
            features = features,
            onTap = { hit, place ->
                tappedMark = hit.mark?.let { TappedMark(it, logTag(viewModel.uiState.value.window?.log)) }
                tappedPin = hit.pin
                if (hit.selection == null) {
                    viewModel.onNothingTapped()
                } else {
                    onUserPan() // following would take the tapped place away
                    viewModel.select(hit.selection)
                    // Cards and the sheet are about to open: once they are laid out, the tapped place is moved clear of them.
                    lastTap = Tap(place)
                }
            },
            onDragStart = onUserPan, // following would move the track under the finger
            onDragSelect = viewModel::select,
            onPan = onUserPan,
        )
    }

    companion object {
        /** What of it survives a rotation and a visit to the Timeline. */
        val Saver: Saver<MapScreenState, Any> = listSaver<MapScreenState, Any?>(
            save = { listOf(it.tappedMark?.id, it.tappedMark?.log, it.showFilters, it.tappedPin) },
            restore = { saved ->
                val mark = (saved[0] as Long?)?.let { TappedMark(it, saved[1] as Int) }
                MapScreenState(mark, showFilters = saved[2] as Boolean, tappedPin = saved[3] as Long?)
            },
        )
    }
}

/** The control bar; [onMove] is called when it takes over the camera. */
@Composable
private fun MapControlBar(
    viewModel: MapViewModel,
    range: Pair<Long, Long>,
    controls: MapControls,
    tracking: Boolean,
    onMove: () -> Unit,
) {
    ControlBar(
        range.first, range.second, controls, tracking,
        timeText = { TIME_FORMAT.format(Instant.ofEpochMilli(it)) },
        actions = ControlActions(
            onTogglePlay = {
                onMove()
                viewModel.togglePlay(range.first, range.second)
            },
            onSpeed = viewModel::setSpeed,
            onFollow = {
                onMove()
                viewModel.follow()
            },
            onNavigate = {
                onMove()
                viewModel.navigate(it)
            },
            onPlayhead = viewModel::movePlayhead,
            onSelect = viewModel::select,
        ),
    )
}

/** What the Filters sheet does; [onMove] is called when that takes over the camera: another time range is fitted. */
internal fun filterActions(viewModel: MapViewModel, onMove: () -> Unit) = FilterActions(
    onTimeFilterChange = {
        onMove()
        viewModel.setTimeFilter(it)
    },
    onHideInaccurateChange = viewModel::setHideInaccurate,
    onMergeStationaryChange = viewModel::setMergeStationary,
    onLayerChange = viewModel::setLayer,
    onDetectionChange = viewModel::setDetection,
    onResetDetection = viewModel::resetDetection,
)

private val SHEET_MAX_HEIGHT = 240.dp
