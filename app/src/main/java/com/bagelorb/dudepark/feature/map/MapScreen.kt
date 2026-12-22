package com.bagelorb.dudepark.feature.map

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.PointF
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.labels.EditKind
import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.Undo
import com.bagelorb.dudepark.core.labels.ui.SelectionActionSheet
import com.bagelorb.dudepark.core.labels.ui.SelectionSheetCallbacks
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.label
import com.bagelorb.dudepark.core.ui.mostLikelyText
import com.bagelorb.dudepark.core.ui.timeFilterShortLabel
import com.bagelorb.dudepark.domain.labels.MergeDirection
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.collectLatest
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** The map screen: the map with its overlays (with a selection, the action sheet among them) and the control bar under it. */
@Composable
fun MapScreen(
    viewModel: MapViewModel,
    modifier: Modifier = Modifier,
    focus: MapFocus? = null,
    onFocusShown: () -> Unit = {},
    onShowInTimeline: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val controls by viewModel.controls.collectAsStateWithLifecycle()
    val features = state.features
    val filters = state.filters
    val selection = controls.selection

    val context = LocalContext.current
    val mapView = remember {
        MapLibre.getInstance(context)
        MapView(context)
    }
    MapViewLifecycle(mapView)

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var tapped by remember { mutableStateOf<FixPoint?>(null) }
    var tappedMark by remember { mutableStateOf<Long?>(null) }
    var inspection by remember { mutableStateOf<LocInspection?>(null) }
    var showFilters by remember { mutableStateOf(false) }
    // The time filter the camera was last fitted for, and whether the camera was ever set (to the default view for an empty log).
    var cameraPlacedFor by remember { mutableStateOf<TimeFilter?>(null) }
    var cameraSet by remember { mutableStateOf(false) }
    var handledCameraRequest by rememberSaveable { mutableIntStateOf(0) }
    val currentFeatures by rememberUpdatedState(features)
    val tapRadiusPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    // The action sheet's share of the map as measured, and with a selection the camera centres above it.
    var mapHeight by remember { mutableIntStateOf(0) }
    val cover = with(LocalDensity.current) {
        sheetCover(mapHeight.toFloat(), SHEET_MAX_HEIGHT.toPx(), SHEET_BOTTOM_GAP.toPx(), SHEET_MIN_HEIGHT.toPx())
    }
    val bottomPadding = cameraBottomPadding(sheetOpen = selection != null, cover)
    val currentBottomPadding by rememberUpdatedState(bottomPadding)
    var lastTap by remember { mutableStateOf<Tap?>(null) }
    var topCardsBottom by remember { mutableFloatStateOf(0f) }
    val tapMarginPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    fun moveTo(readyMap: MapLibreMap, target: CameraTarget) =
        MapLibreAdapter.moveCamera(readyMap, target, mapView.width, mapView.height, currentBottomPadding)

    // Edge-to-edge: the MapView sits under the status bar, so keep its compass clear of it (the control bar covers the navigation bar).
    val density = LocalDensity.current
    val bars = WindowInsets.systemBars
    val layoutDirection = LocalLayoutDirection.current
    LaunchedEffect(map, bars, density, layoutDirection) {
        val readyMap = map ?: return@LaunchedEffect
        with(density) {
            val left = bars.getLeft(this, layoutDirection)
            val top = bars.getTop(this)
            val right = bars.getRight(this, layoutDirection)
            // The bars below the map cover the system navigation bar, so it is not under the map.
            val bottom = 0
            val margin = MAP_CONTROL_MARGIN.roundToPx()
            val attributionStart = ATTRIBUTION_START_MARGIN.roundToPx()
            readyMap.uiSettings.setLogoMargins(left + margin, 0, 0, bottom + margin)
            readyMap.uiSettings.setAttributionMargins(left + attributionStart, 0, 0, bottom + margin)
            readyMap.uiSettings.setCompassMargins(0, top + margin, right + margin, 0)
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { loaded ->
            loaded.uiSettings.isAttributionEnabled = true
            loaded.uiSettings.isLogoEnabled = true
            loaded.addOnMapClickListener { latLng ->
                val screen = loaded.projection.toScreenLocation(latLng)
                val area = RectF(screen.x - tapRadiusPx, screen.y - tapRadiusPx, screen.x + tapRadiusPx, screen.y + tapRadiusPx)
                fun hit(vararg layers: String, property: String) =
                    loaded.queryRenderedFeatures(area, *layers).firstOrNull()?.getNumberProperty(property)?.toLong()
                val mark = hit(MapLibreAdapter.PARKING_LAYER, property = MapLibreAdapter.ID_PROPERTY)
                val dot = if (mark == null) hit(MapLibreAdapter.DOTS_LAYER, property = MapLibreAdapter.INDEX_PROPERTY)?.toInt() else null
                val piece = if (mark == null && dot == null) {
                    hit(*MapLibreAdapter.TAPPABLE_LINE_LAYERS, property = MapLibreAdapter.INDEX_PROPERTY)?.toInt()
                } else {
                    null
                }
                val points = currentFeatures?.points.orEmpty()
                tappedMark = mark
                tapped = dot?.let(points::getOrNull)
                val selected = tapped?.let(::selectionOf) ?: piece?.let { selectionOfPiece(points, it) }
                if (selected != null) viewModel.select(selected) else viewModel.clearSelection()
                // Cards and the sheet are about to open: once they are laid out, the tapped place is moved clear of them.
                if (selected != null) lastTap = Tap(tapped?.let { LatLng(it.position.latitude, it.position.longitude) } ?: latLng)
                mark != null || selected != null
            }
            installDragSelection(mapView, loaded, tapRadiusPx, { currentFeatures?.points.orEmpty() }, viewModel::select) {
                tapped = null
                viewModel.onUserPan() // following would move the track under the finger
            }
            loaded.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) viewModel.onUserPan()
            }
            loaded.setStyle(Style.Builder().fromUri(MapLibreAdapter.STYLE_URL)) { loadedStyle ->
                MapLibreAdapter.addLayers(loadedStyle, context)
                style = loadedStyle
            }
            map = loaded
        }
    }

    // MapLibre keeps the padding for every later move. Changing it must not move what is on the screen (a drag may be going on),
    // so the camera's target becomes what is already at the new centre.
    LaunchedEffect(map, bottomPadding) {
        val readyMap = map ?: return@LaunchedEffect
        if ((readyMap.cameraPosition.padding?.getOrNull(3) ?: 0.0) == bottomPadding.toDouble() || mapView.height == 0) return@LaunchedEffect
        val centre = PointF(mapView.width / 2f, centreY(mapView.height.toFloat(), bottomPadding))
        val target = readyMap.projection.fromScreenLocation(centre)
        readyMap.moveCamera(CameraUpdateFactory.newLatLngPadding(target, 0.0, 0.0, 0.0, bottomPadding.toDouble()))
    }
    LaunchedEffect(lastTap) {
        val place = lastTap?.place ?: return@LaunchedEffect
        val readyMap = map ?: return@LaunchedEffect
        repeat(2) { withFrameNanos {} } // the frame that composes the cards, and the one that has laid them out
        val height = mapView.height.toFloat()
        val shift = tapShift(readyMap.projection.toScreenLocation(place).y, height, cover.covered, topCardsBottom, tapMarginPx)
        if (shift != 0f) {
            viewModel.onUserPan()
            val centre = PointF(mapView.width / 2f, centreY(height, currentBottomPadding) + shift)
            readyMap.moveCamera(CameraUpdateFactory.newLatLng(readyMap.projection.fromScreenLocation(centre)))
        }
    }

    // New data goes into the existing sources; the camera is fitted once per time filter (to the first features of its window,
    // which is why the state carries them together), so panning isn't undone by every new fix. A window without fixes leaves the camera alone.
    LaunchedEffect(map, style, features) {
        val readyMap = map
        val readyStyle = style
        if (readyMap == null || readyStyle == null || features == null) return@LaunchedEffect
        MapLibreAdapter.update(readyStyle, features)
        when (cameraAction(cameraPlacedFor, filters.time, features.camera, cameraSet)) {
            CameraAction.Fit -> {
                moveTo(readyMap, features.camera)
                cameraPlacedFor = filters.time
                cameraSet = true
            }
            CameraAction.ShowDefault -> {
                moveTo(readyMap, features.camera)
                cameraSet = true
            }
            CameraAction.Keep -> Unit
        }
    }

    LaunchedEffect(style, features, state.labels, state.disagreements, state.parkingMarks, state.detection) {
        val readyStyle = style ?: return@LaunchedEffect
        val points = features?.points ?: return@LaunchedEffect
        MapLibreAdapter.updateTruth(readyStyle, labelBands(points, state.labels), stretchPaths(points, state.disagreements), state.parkingMarks)
        MapLibreAdapter.updateTicks(readyStyle, state.detection?.let { segmentTicks(points, it.maxGap) }.orEmpty())
    }
    LaunchedEffect(style, state.layers) { style?.let { MapLibreAdapter.setLayers(it, state.layers) } }
    LaunchedEffect(style, features, selection) {
        val readyStyle = style ?: return@LaunchedEffect
        val shown = features ?: return@LaunchedEffect
        val path = selection?.let { trackSlice(shown.points, it.startMillis, it.endMillis) }.orEmpty()
        MapLibreAdapter.updateSelection(readyStyle, shown, selection, path)
    }

    // A place to show (from the Timeline) wins over the fit, which is then done for this time filter: it is applied after the effect above.
    LaunchedEffect(map, style, focus) {
        val readyMap = map
        if (readyMap == null || style == null || focus == null) return@LaunchedEffect
        viewModel.onUserPan() // or following a live track would take the camera away again at the next loc
        moveTo(readyMap, CameraTarget.Single(GeoPoint(focus.latitude, focus.longitude)))
        cameraPlacedFor = filters.time
        cameraSet = true
        onFocusShown()
    }

    val range = features?.points?.let(::scrubberRange)
    val cursor = controls.playheadMillis?.let { time -> features?.points?.let { cursorAt(it, time) } }
    LaunchedEffect(style, cursor) { style?.let { MapLibreAdapter.setCursor(it, cursor) } }
    // Playback: a step per frame, and the camera moves with the cursor (never queued animations).
    LaunchedEffect(controls.playing, range?.second) {
        if (!controls.playing) return@LaunchedEffect
        val end = range?.second ?: return@LaunchedEffect
        var last = withFrameMillis { it }
        while (true) {
            withFrameMillis {
                viewModel.advance(it - last, end)
                last = it
            }
        }
    }
    LaunchedEffect(controls.playing, cursor) {
        if (controls.playing && cursor != null) map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(cursor.latitude, cursor.longitude)))
    }
    LaunchedEffect(map, controls.cameraRequest, cursor) {
        val readyMap = map ?: return@LaunchedEffect
        if (controls.cameraRequest == handledCameraRequest || cursor == null) return@LaunchedEffect
        readyMap.moveCamera(CameraUpdateFactory.newLatLng(LatLng(cursor.latitude, cursor.longitude)))
        handledCameraRequest = controls.cameraRequest
    }
    // Follow live: while tracking, keep the newest loc in the middle until the user pans.
    LaunchedEffect(map, state.tracking, controls.following, state.newestLoc) {
        val newest = state.newestLoc ?: return@LaunchedEffect
        if (state.tracking && controls.following) map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(newest.latitude, newest.longitude)))
    }

    val snackbar = remember { SnackbarHostState() }
    EditSnackbar(viewModel, snackbar)

    Column(modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).onSizeChanged { mapHeight = it.height }) {
            AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize())
            if (features != null && features.points.isEmpty()) {
                Card(Modifier.align(Alignment.Center).padding(16.dp)) {
                    Text(stringResource(if (state.logIsEmpty) R.string.map_empty else R.string.map_empty_range), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                }
            }
            // Filters button, agreement card and tap card share one column at the top, so they never overlap; the end padding keeps the compass free.
            Column(
                Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 16.dp, top = 16.dp, end = 72.dp).fillMaxWidth()
                    .onGloballyPositioned { topCardsBottom = it.positionInParent().y + it.size.height },
            ) {
                Row(Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = { showFilters = true }) { Text(stringResource(R.string.map_filters, timeFilterShortLabel(filters.time))) }
                    Spacer(Modifier.weight(1f))
                    state.agreement?.let { AgreementCard(it) }
                }
                tapped?.let { point -> TapCard(point, { inspection = viewModel.inspect(point) }, Modifier.padding(top = 8.dp).fillMaxWidth()) }
                state.parkingMarks.firstOrNull { it.id == tappedMark }?.let { mark ->
                    ParkingCard(
                        mark, TIME_FORMAT.format(Instant.ofEpochMilli(mark.timeMillis)), state.readOnly,
                        onDelete = {
                            viewModel.deleteParkingMark(mark)
                            tappedMark = null
                        },
                        onClose = { tappedMark = null },
                        Modifier.padding(top = 8.dp).fillMaxWidth(),
                    )
                }
            }
            // Bottom left, above the attribution (which sits 8 dp from the bottom of the map); the action sheet takes its place.
            if (selection == null) MapLegend(
                expanded = filters.showLegend,
                onToggle = { viewModel.setShowLegend(!filters.showLegend) },
                // The height is capped so that, on a short screen, it stops below the room the top column may take, and scrolls instead.
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
                    .padding(start = 16.dp, bottom = LEGEND_BOTTOM_MARGIN)
                    .heightIn(max = (maxHeight - LEGEND_BOTTOM_MARGIN - TOP_COLUMN_RESERVE).coerceAtLeast(LEGEND_MIN_HEIGHT)),
                layers = state.layers,
            )
            // Over the map, not under it: the map must keep its size, or a drag that opens the sheet would select the wrong places.
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                SnackbarHost(snackbar)
                if (selection != null) {
                    val playhead = controls.playheadMillis
                    SelectionActionSheet(
                        title = selectionTitle(selection),
                        actions = viewModel.actionsFor(selection, state, playhead),
                        callbacks = SelectionSheetCallbacks(
                            onAssign = viewModel::assign,
                            onSplit = viewModel::split,
                            onMergePrevious = { viewModel.merge(it, MergeDirection.PREVIOUS) },
                            onMergeNext = { viewModel.merge(it, MergeDirection.NEXT) },
                            onClearLabel = viewModel::clearLabel,
                            onParkingMark = viewModel::markParking,
                            onClose = {
                                viewModel.clearSelection()
                                tapped = null
                            },
                            onZoom = {
                                features?.let { shown -> selectionCamera(shown.points, selection) }?.let {
                                    viewModel.onUserPan()
                                    map?.let { readyMap -> moveTo(readyMap, it) }
                                }
                            },
                            onShowInTimeline = onShowInTimeline,
                        ),
                        modifier = with(LocalDensity.current) {
                            Modifier.padding(bottom = cover.gap.toDp()).heightIn(max = cover.sheetHeight.toDp())
                        },
                        selectionKey = selection,
                    )
                }
            }
        }
        if (range != null) {
            ControlBar(
                range.first, range.second, controls, state.tracking,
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
    }

    inspection?.let { InspectDialog(it, onClose = { inspection = null }) }
    if (showFilters) {
        val actions = FilterActions(
            onTimeFilterChange = viewModel::setTimeFilter,
            onHideInaccurateChange = viewModel::setHideInaccurate,
            onMergeStationaryChange = viewModel::setMergeStationary,
            onLayerChange = viewModel::setLayer,
            onDetectionChange = viewModel::setDetection,
            onResetDetection = viewModel::resetDetection,
        )
        FiltersSheet(filters, state.layers, state.settings, viewModel::today, actions, onDismiss = { showFilters = false })
    }
}

/** "14:02:00 – 14:31:00", or the moment itself for a loc. */
private fun selectionTitle(selection: Selection): String {
    val start = TIME_FORMAT.format(Instant.ofEpochMilli(selection.startMillis))
    return if (selection.lengthMillis == 0L) start else "$start – ${TIME_FORMAT.format(Instant.ofEpochMilli(selection.endMillis))}"
}

/** "Labelled 14:02–14:31 as Vehicle · Undo" after each edit of the action sheet. */
@Composable
private fun EditSnackbar(viewModel: MapViewModel, host: SnackbarHostState) {
    val context = LocalContext.current
    LaunchedEffect(viewModel, host) {
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
        fun at(millis: Long) = time.format(Instant.ofEpochMilli(millis))
        viewModel.edits.collectLatest { outcome ->
            val message = when (outcome) {
                EditOutcome.Unchanged -> context.getString(R.string.map_edit_unchanged)
                EditOutcome.Refused -> context.getString(R.string.map_edit_refused)
                is EditOutcome.Edited -> when (outcome.kind) {
                    EditKind.ASSIGNED -> context.getString(
                        R.string.map_edit_assigned, at(outcome.startMillis), at(outcome.endMillis),
                        outcome.labelClass?.let { context.getString(ActivityClass.valueOf(it.name).label()) }.orEmpty(),
                    )
                    EditKind.CLEARED -> context.getString(R.string.map_edit_cleared, at(outcome.startMillis), at(outcome.endMillis))
                    EditKind.SPLIT -> context.getString(R.string.map_edit_split, at(outcome.startMillis))
                    EditKind.MERGED -> context.getString(R.string.map_edit_merged, at(outcome.startMillis), at(outcome.endMillis))
                    EditKind.PARKING_ADDED -> context.getString(R.string.map_edit_parking_added, at(outcome.startMillis))
                    EditKind.PARKING_DELETED -> context.getString(R.string.map_edit_parking_deleted)
                }
            }
            val undo = (outcome as? EditOutcome.Edited)?.undo?.takeIf { it != Undo.None }
            val result = host.showSnackbar(message, undo?.let { context.getString(R.string.map_edit_undo) }, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed && undo != null) viewModel.undo(undo)
        }
    }
}

/**
 * Long-press on the track and drag selects from the loc nearest the press to the one nearest the release; the map's gestures are
 * off until the finger lifts, so the drag doesn't pan it.
 */
@SuppressLint("ClickableViewAccessibility") // the listener only watches; the MapView keeps handling its touches
private fun installDragSelection(
    mapView: MapView,
    map: MapLibreMap,
    radiusPx: Float,
    points: () -> List<FixPoint>,
    onSelect: (Selection) -> Unit,
    onStart: () -> Unit,
) {
    var anchor: FixPoint? = null
    map.addOnMapLongClickListener { latLng ->
        val all = points()
        val maxMeters = radiusPx * map.projection.getMetersPerPixelAtLatitude(latLng.latitude)
        val press = nearestPointIndex(all, GeoPoint(latLng.latitude, latLng.longitude), maxMeters)?.let(all::getOrNull)
        if (press != null) {
            anchor = press
            map.uiSettings.setAllGesturesEnabled(false)
            onStart()
            onSelect(dragSelection(press, press))
        }
        press != null
    }
    mapView.setOnTouchListener { _, event ->
        val press = anchor
        if (press != null) {
            val latLng = map.projection.fromScreenLocation(PointF(event.x, event.y))
            val all = points()
            nearestPointIndex(all, GeoPoint(latLng.latitude, latLng.longitude))?.let { onSelect(dragSelection(press, all[it])) }
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                anchor = null
                map.uiSettings.setAllGesturesEnabled(true)
            }
        }
        false
    }
}

/** The card for a tapped point: a fix's time, or a stationary period's span and fix count; accuracy and the activity estimate at its (start) time. */
@Composable
private fun TapCard(point: FixPoint, onInspect: () -> Unit, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            val period = point.period
            if (period == null) {
                Text(stringResource(R.string.map_fix_time, TIME_FORMAT.format(point.time)), style = MaterialTheme.typography.bodyLarge)
            } else {
                Text(
                    stringResource(R.string.map_period_time, TIME_FORMAT.format(point.time), TIME_FORMAT.format(period.endTime)),
                    style = MaterialTheme.typography.bodyLarge,
                )
                val fixes = stringResource(R.string.map_period_fixes, period.fixCount)
                val text = if (period.outlierCount > 0) {
                    stringResource(R.string.map_period_fixes_with_outliers, fixes, pluralStringResource(R.plurals.map_period_outliers, period.outlierCount, period.outlierCount))
                } else {
                    fixes
                }
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            val accuracy = point.accuracyMeters
                ?.let { stringResource(R.string.gps_accuracy, it) }
                ?: stringResource(R.string.gps_accuracy_unknown)
            Text(stringResource(R.string.home_latest_accuracy, accuracy), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.map_activity_class, stringResource(point.activityClass.label())), style = MaterialTheme.typography.bodyMedium)
            point.activity?.mostLikelyText()?.let {
                val label = if (period == null) R.string.map_fix_activity else R.string.map_period_activity
                Text(stringResource(label, it), style = MaterialTheme.typography.bodyMedium)
            }
            if (period == null) TextButton(onClick = onInspect) { Text(stringResource(R.string.map_inspect)) }
        }
    }
}

/** Forwards the lifecycle of the host to [mapView], as MapLibre requires, and releases it when it leaves the composition. */
@Composable
private fun MapViewLifecycle(mapView: MapView) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    DisposableEffect(lifecycle, mapView) {
        val forwarder = MapViewForwarder(mapView)
        val observer = LifecycleEventObserver { _, event -> forwarder.onEvent(event) }
        val callbacks = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            override fun onLowMemory() = mapView.onLowMemory()

            @Deprecated("Superseded by onLowMemory for our purposes")
            override fun onTrimMemory(level: Int) = Unit
        }
        lifecycle.addObserver(observer)
        context.registerComponentCallbacks(callbacks)
        onDispose {
            lifecycle.removeObserver(observer)
            context.unregisterComponentCallbacks(callbacks)
            forwarder.release()
        }
    }
}

/**
 * Calls the [MapView] lifecycle methods in order, each at most once per cycle, so [release] can finish a
 * lifecycle that the composition left before the owner did (e.g. a screen popped from the back stack).
 */
private class MapViewForwarder(private val mapView: MapView) {
    private var created = false
    private var started = false
    private var resumed = false

    fun onEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_CREATE -> if (!created) {
                mapView.onCreate(null as Bundle?)
                created = true
            }
            Lifecycle.Event.ON_START -> if (!started) {
                mapView.onStart()
                started = true
            }
            Lifecycle.Event.ON_RESUME -> if (!resumed) {
                mapView.onResume()
                resumed = true
            }
            Lifecycle.Event.ON_PAUSE -> pause()
            Lifecycle.Event.ON_STOP -> stop()
            Lifecycle.Event.ON_DESTROY -> release()
            else -> Unit
        }
    }

    fun release() {
        pause()
        stop()
        if (created) {
            mapView.onDestroy()
            created = false
        }
    }

    private fun pause() {
        if (resumed) {
            mapView.onPause()
            resumed = false
        }
    }

    private fun stop() {
        if (started) {
            mapView.onStop()
            started = false
        }
    }
}

/** A tap that selected something; each one is new, also at the same place. */
private class Tap(val place: LatLng)

private val TAP_RADIUS = 24.dp
private val MAP_CONTROL_MARGIN = 8.dp
private val SHEET_MAX_HEIGHT = 240.dp

/** On a short map the gap under the sheet shrinks before the sheet gets lower than this. */
private val SHEET_MIN_HEIGHT = 120.dp

/** Where there is room, the sheet stops above the logo and attribution button, which must stay visible. */
private val SHEET_BOTTOM_GAP = 48.dp

/** The legend sits above the logo and attribution button (about 48 dp high, 8 dp from the bottom). */
private val LEGEND_BOTTOM_MARGIN = 64.dp

/** The room kept for the top column: status bar, Filters button and a tap card. The legend scrolls inside what is left. */
private val TOP_COLUMN_RESERVE = 280.dp
private val LEGEND_MIN_HEIGHT = 40.dp

/** Room for the logo that MapLibre puts left of the attribution button. */
private val ATTRIBUTION_START_MARGIN = 92.dp

private val TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
