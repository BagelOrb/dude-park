package com.bagelorb.dudepark.feature.map.maplibre

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.MapUiState
import com.bagelorb.dudepark.feature.map.ShownOverlays
import com.bagelorb.dudepark.feature.map.segmentTicks
import com.bagelorb.dudepark.feature.map.shownLayers
import com.bagelorb.dudepark.feature.map.trackSlice

/**
 * The raw data as drawn: the track, the parking marks and ticks, the layer switches, [selection] and [cursor]. Nothing without the
 * raw data in [overlays].
 */
@Composable
fun MapLayerEffects(host: MapHost, ui: State<MapUiState>, overlays: ShownOverlays, selection: Selection?, cursor: GeoPoint?) {
    val state by ui
    val features = state.features
    val style = host.style
    // New data goes into the existing sources.
    LaunchedEffect(style, features) {
        val readyStyle = host.style ?: return@LaunchedEffect
        if (features != null) MapLibreAdapter.update(readyStyle, features)
    }
    LaunchedEffect(style, features, state.parkingMarks, state.detection, overlays.unknownAccuracyMeters) {
        val readyStyle = host.style ?: return@LaunchedEffect
        val points = features?.points ?: return@LaunchedEffect
        MapLibreAdapter.updateParkingMarks(readyStyle, state.parkingMarks, overlays.unknownAccuracyMeters)
        MapLibreAdapter.updateTicks(readyStyle, state.detection?.let { segmentTicks(points, it.maxGap) }.orEmpty())
    }
    val layers = shownLayers(state.layers, overlays.rawData)
    LaunchedEffect(style, layers) { host.style?.let { MapLibreAdapter.setLayers(it, layers) } }
    LaunchedEffect(style, features, selection) {
        val readyStyle = host.style ?: return@LaunchedEffect
        val shown = features ?: return@LaunchedEffect
        val paths = selection?.let { trackSlice(shown.points, it.startMillis, it.endMillis) }.orEmpty()
        MapLibreAdapter.updateSelection(readyStyle, shown, selection, paths)
    }
    LaunchedEffect(style, cursor) { host.style?.let { MapLibreAdapter.setCursor(it, cursor) } }
}

/** The park pins that are on, in their looks. */
@Composable
fun ParkPinEffect(host: MapHost, overlays: ShownOverlays) {
    val context = LocalContext.current
    LaunchedEffect(host.style, overlays.pins, overlays.looks, overlays.unknownAccuracyMeters) {
        host.style?.let { ParkPinLayer.update(it, context, overlays) }
    }
}
