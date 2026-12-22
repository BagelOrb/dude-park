package com.bagelorb.dudepark.feature.map.maplibre

import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.feature.map.CameraAction
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.MapControls
import com.bagelorb.dudepark.feature.map.MapFeatures
import com.bagelorb.dudepark.feature.map.MapUiState
import com.bagelorb.dudepark.feature.map.MapViewModel
import com.bagelorb.dudepark.feature.map.SheetCover
import com.bagelorb.dudepark.feature.map.cameraAction
import com.bagelorb.dudepark.feature.map.centreY
import com.bagelorb.dudepark.feature.map.cursorAt
import com.bagelorb.dudepark.feature.map.selectionCamera
import com.bagelorb.dudepark.feature.map.tapShift
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng

/** A tap that selected something; each one is new, also at the same place. */
class Tap(val place: GeoPoint)

/** Where the action sheet covers the map, and the cards at its top. All lengths are pixels. */
class MapInsets(
    val cover: SheetCover,
    /** The camera centres above this much of the bottom of the map. */
    val bottomPadding: Float,
    val topCardsBottom: () -> Float,
)

/** The screen's states, read as state so that an effect sees their values at the time it runs. */
class MapStates(val ui: State<MapUiState>, val controls: State<MapControls>, val mapRequest: State<Boolean>)

/** A place the Timeline asks to show; [onShown] clears the request. */
class FocusRequest(val place: MapFocus?, val onShown: () -> Unit)

/**
 * Everything that moves the camera by itself. The order of the effects is the rule: of those that fire together, the later one
 * wins. So a fit of new data comes first, then a place or selection asked for by the Timeline, then the playback, previous and
 * next, and last following the newest loc.
 *
 * [FitEffect] also puts new [MapFeatures] on the map, right before fitting them, so the layer effects come after this.
 */
@Composable
fun MapCameraEffects(
    host: MapHost,
    viewModel: MapViewModel,
    states: MapStates,
    insets: MapInsets,
    lastTap: Tap?,
    focus: FocusRequest,
    cursor: GeoPoint?,
) {
    val placement = remember { CameraPlacement() }
    val currentBottomPadding = rememberUpdatedState(insets.bottomPadding)
    val moveTo: (CameraTarget) -> Unit = { host.moveTo(it, currentBottomPadding.value) }

    SheetPadding(host, insets.bottomPadding)
    TapShift(host, viewModel, lastTap, insets)
    FitEffect(host, states.ui, placement, moveTo)
    FocusEffect(host, viewModel, states.ui, focus, placement, moveTo)
    ShowSelectionEffect(host, viewModel, states, placement, moveTo)
    FollowEffects(host, states, cursor)
}

/** The time filter the camera was last fitted for, and whether it was ever set (to the default view for an empty log). */
private class CameraPlacement {
    var fittedFor by mutableStateOf<TimeFilter?>(null)
    var set by mutableStateOf(false)

    fun placedFor(time: TimeFilter) {
        fittedFor = time
        set = true
    }
}

// New data goes into the existing sources; the camera is fitted once per time filter (to the first features of its window,
// which is why the state carries them together), so panning isn't undone by every new loc. A window without locs leaves
// the camera alone.
@Composable
private fun FitEffect(host: MapHost, ui: State<MapUiState>, placement: CameraPlacement, moveTo: (CameraTarget) -> Unit) {
    val state by ui
    val features = state.features
    val time = state.filters.time
    val map = host.map
    val style = host.style
    LaunchedEffect(map, style, features) {
        val readyStyle = host.style
        if (host.map == null || readyStyle == null || features == null) return@LaunchedEffect
        MapLibreAdapter.update(readyStyle, features)
        when (cameraAction(placement.fittedFor, time, features.camera, placement.set)) {
            CameraAction.Fit -> {
                moveTo(features.camera)
                placement.placedFor(time)
            }
            CameraAction.ShowDefault -> {
                moveTo(features.camera)
                placement.set = true
            }
            CameraAction.Keep -> Unit
        }
    }
}

// A place to show (from the Timeline) wins over the fit, which is then done for this time filter: it is applied after [FitEffect].
@Composable
private fun FocusEffect(
    host: MapHost,
    viewModel: MapViewModel,
    ui: State<MapUiState>,
    focus: FocusRequest,
    placement: CameraPlacement,
    moveTo: (CameraTarget) -> Unit,
) {
    val state by ui
    val features = state.features
    val time = state.filters.time
    val map = host.map
    val style = host.style
    val place = focus.place
    val onFocusShown = focus.onShown
    LaunchedEffect(map, style, place, time, features) {
        if (host.map == null || host.style == null || place == null) return@LaunchedEffect
        if (!viewModel.showsCurrentRange(state)) return@LaunchedEffect
        viewModel.onUserPan() // or following a live track would take the camera away again at the next loc
        moveTo(CameraTarget.Single(GeoPoint(place.latitude, place.longitude)))
        placement.placedFor(time)
        onFocusShown()
    }
}

// *Show on map* from the Timeline: the camera goes to the shared selection, else the playhead.
@Composable
private fun ShowSelectionEffect(
    host: MapHost,
    viewModel: MapViewModel,
    states: MapStates,
    placement: CameraPlacement,
    moveTo: (CameraTarget) -> Unit,
) {
    val state by states.ui
    val controls by states.controls
    val mapRequest by states.mapRequest
    val features = state.features
    val time = state.filters.time
    val map = host.map
    val style = host.style
    LaunchedEffect(map, style, features, time, mapRequest) {
        if (!mapRequest || features == null) return@LaunchedEffect
        if (host.map == null || host.style == null || !viewModel.showsCurrentRange(state)) return@LaunchedEffect
        val target = controls.selection?.let { selectionCamera(features.points, it) }
            ?: controls.playheadMillis?.let { cursorAt(features.points, it) }?.let { CameraTarget.Single(it) }
        if (target != null) {
            viewModel.onUserPan()
            moveTo(target)
            placement.placedFor(time)
        }
        viewModel.mapShown()
    }
}

// The moves that keep the zoom: playback, previous and next, and following the newest loc.
@Composable
private fun FollowEffects(host: MapHost, states: MapStates, cursor: GeoPoint?) {
    val state by states.ui
    val controls by states.controls
    val map = host.map
    var handledCameraRequest by rememberSaveable { mutableIntStateOf(0) }
    // Playback: the camera moves with the cursor (never queued animations).
    LaunchedEffect(controls.playing, cursor) {
        if (controls.playing && cursor != null) host.centreOn(cursor)
    }
    LaunchedEffect(map, controls.cameraRequest, cursor) {
        if (host.map == null) return@LaunchedEffect
        if (controls.cameraRequest == handledCameraRequest || cursor == null) return@LaunchedEffect
        host.centreOn(cursor)
        handledCameraRequest = controls.cameraRequest
    }
    // Follow live: while tracking, keep the newest loc in the middle until the user pans.
    LaunchedEffect(map, state.tracking, controls.following, state.newestLoc) {
        val newest = state.newestLoc ?: return@LaunchedEffect
        if (state.tracking && controls.following) host.centreOn(GeoPoint(newest.latitude, newest.longitude))
    }
}

/** *Zoom to selection*: fits [selection]'s track of [features], which stops following. */
fun zoomToSelection(host: MapHost, viewModel: MapViewModel, features: MapFeatures?, selection: Selection, bottomPadding: Float) {
    val target = features?.let { selectionCamera(it.points, selection) } ?: return
    viewModel.onUserPan()
    host.moveTo(target, bottomPadding)
}

// MapLibre keeps the padding for every later move. Changing it must not move what is on the screen (a drag may be going on),
// so the camera's target becomes what is already at the new centre.
@Composable
private fun SheetPadding(host: MapHost, bottomPadding: Float) {
    val map = host.map
    LaunchedEffect(map, bottomPadding) {
        val readyMap = host.map ?: return@LaunchedEffect
        val view = host.view
        if ((readyMap.cameraPosition.padding?.getOrNull(3) ?: 0.0) == bottomPadding.toDouble() || view.height == 0) return@LaunchedEffect
        val centre = PointF(view.width / 2f, centreY(view.height.toFloat(), bottomPadding))
        val target = readyMap.projection.fromScreenLocation(centre)
        readyMap.moveCamera(CameraUpdateFactory.newLatLngPadding(target, 0.0, 0.0, 0.0, bottomPadding.toDouble()))
    }
}

/** Moves a tapped place clear of the cards and the sheet that the tap opens. */
@Composable
private fun TapShift(host: MapHost, viewModel: MapViewModel, lastTap: Tap?, insets: MapInsets) {
    val currentBottomPadding by rememberUpdatedState(insets.bottomPadding)
    val marginPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    LaunchedEffect(lastTap) {
        val place = lastTap?.place ?: return@LaunchedEffect
        val readyMap = host.map ?: return@LaunchedEffect
        repeat(2) { withFrameNanos {} } // the frame that composes the cards, and the one that has laid them out
        val view = host.view
        val height = view.height.toFloat()
        val y = readyMap.projection.toScreenLocation(LatLng(place.latitude, place.longitude)).y
        val shift = tapShift(y, height, insets.cover.covered, insets.topCardsBottom(), marginPx)
        if (shift != 0f) {
            viewModel.onUserPan()
            val centre = PointF(view.width / 2f, centreY(height, currentBottomPadding) + shift)
            readyMap.moveCamera(CameraUpdateFactory.newLatLng(readyMap.projection.fromScreenLocation(centre)))
        }
    }
}

private fun MapHost.moveTo(target: CameraTarget, bottomPadding: Float) {
    val readyMap = map ?: return
    MapLibreAdapter.moveCamera(readyMap, target, view.width, view.height, bottomPadding)
}

/** Centres on [point], keeping the zoom. */
private fun MapHost.centreOn(point: GeoPoint) {
    map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(point.latitude, point.longitude)))
}
