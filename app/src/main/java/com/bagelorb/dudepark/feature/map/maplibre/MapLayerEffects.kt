package com.bagelorb.dudepark.feature.map.maplibre

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.MapLayers
import com.bagelorb.dudepark.feature.map.MapUiState
import com.bagelorb.dudepark.feature.map.ShownOverlays
import com.bagelorb.dudepark.feature.map.labelBands
import com.bagelorb.dudepark.feature.map.segmentTicks
import com.bagelorb.dudepark.feature.map.stretchPaths
import com.bagelorb.dudepark.feature.map.trackSlice

/**
 * The raw data as drawn: the track, the labels, disagreements, parking marks and ticks, the layer switches, [selection] and
 * [cursor]. Nothing without [rawData].
 */
@Composable
fun MapLayerEffects(host: MapHost, ui: State<MapUiState>, rawData: Boolean, selection: Selection?, cursor: GeoPoint?) {
    val state by ui
    val features = state.features
    val style = host.style
    // New data goes into the existing sources.
    LaunchedEffect(style, features) {
        val readyStyle = host.style ?: return@LaunchedEffect
        if (features != null) MapLibreAdapter.update(readyStyle, features)
    }
    LaunchedEffect(style, features, state.labels, state.disagreements, state.parkingMarks, state.detection) {
        val readyStyle = host.style ?: return@LaunchedEffect
        val points = features?.points ?: return@LaunchedEffect
        val bands = labelBands(points, state.labels)
        MapLibreAdapter.updateTruth(readyStyle, bands, stretchPaths(points, state.disagreements), state.parkingMarks)
        MapLibreAdapter.updateTicks(readyStyle, state.detection?.let { segmentTicks(points, it.maxGap) }.orEmpty())
    }
    val layers = if (rawData) state.layers else MapLayers(shown = emptySet())
    LaunchedEffect(style, layers) { host.style?.let { MapLibreAdapter.setLayers(it, layers) } }
    LaunchedEffect(style, features, selection) {
        val readyStyle = host.style ?: return@LaunchedEffect
        val shown = features ?: return@LaunchedEffect
        val path = selection?.let { trackSlice(shown.points, it.startMillis, it.endMillis) }.orEmpty()
        MapLibreAdapter.updateSelection(readyStyle, shown, selection, path)
    }
    LaunchedEffect(style, cursor) { host.style?.let { MapLibreAdapter.setCursor(it, cursor) } }
}

/** The park pins that are on, in their looks. */
@Composable
fun ParkPinEffect(host: MapHost, overlays: ShownOverlays) {
    val context = LocalContext.current
    LaunchedEffect(host.style, overlays.pins, overlays.looks) {
        host.style?.let { ParkPinLayer.update(it, context, overlays.pins, overlays.looks) }
    }
}
