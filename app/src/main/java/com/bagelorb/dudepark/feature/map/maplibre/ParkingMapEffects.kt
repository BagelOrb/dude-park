package com.bagelorb.dudepark.feature.map.maplibre

import android.content.Context
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.parkings.PinMarker
import com.bagelorb.dudepark.feature.map.parkings.TripLine
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.gestures.MoveGestureDetector
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * The map of the parkings: [markers], [me], the [way] of a trip, [onPan] when a finger drags the map, [onMove] when it moves it in
 * any way, zooming included, [onTap] with the index of a tapped marker, and [onTrip] with that of one of the [trips]. These must read what
 * changes.
 */
@Composable
fun ParkingMapEffects(
    host: MapHost,
    markers: List<PinMarker>,
    me: GeoPoint?,
    way: List<GeoPoint>,
    onPan: () -> Unit,
    onMove: () -> Unit,
    onTap: (Int) -> Unit,
    trips: List<TripLine> = emptyList(),
    onTrip: (Int) -> Unit = {},
) {
    val radiusPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    val content = object : MapContent {
        override fun onMapLoaded(view: MapView, map: MapLibreMap) {
            // North stays up, so there is no compass to keep clear of the buttons.
            map.uiSettings.isCompassEnabled = false
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            map.addOnMoveListener(PanListener(onPan))
            map.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) onMove() }
            map.addOnMapClickListener { at ->
                val area = pinTouchArea(map.projection.toScreenLocation(at), radiusPx)
                val hit = map.queryRenderedFeatures(area, ParkingLayer.LAYER).firstOrNull()
                val index = hit?.getNumberProperty(ParkingLayer.INDEX_PROPERTY)?.toInt()
                index?.let(onTap)
                // A pin goes before the lines that lead to it.
                val trip = if (index == null) tripAt(map, at, radiusPx) else null
                trip?.let(onTrip)
                index != null || trip != null
            }
        }

        override fun onStyleLoaded(style: Style, context: Context) = ParkingLayer.add(style)
    }
    MapContentEffects(host, content)
    val context = LocalContext.current
    LaunchedEffect(host.style, markers) { host.style?.let { ParkingLayer.update(it, context, markers) } }
    LaunchedEffect(host.style, way) { host.style?.let { ParkingLayer.updateWay(it, way) } }
    LaunchedEffect(host.style, trips) { host.style?.let { ParkingLayer.updateTrips(it, trips) } }
    LaunchedEffect(host.style, me) { host.style?.let { ParkingLayer.updateMe(it, me) } }
}

/** The index of the topmost trip within [radiusPx] of [at]. */
private fun tripAt(map: MapLibreMap, at: LatLng, radiusPx: Float): Int? {
    val screen = map.projection.toScreenLocation(at)
    val area = RectF(screen.x - radiusPx, screen.y - radiusPx, screen.x + radiusPx, screen.y + radiusPx)
    return map.queryRenderedFeatures(area, ParkingLayer.TRIPS_LAYER, ParkingLayer.STOPS_LAYER)
        .maxOfOrNull { it.getNumberProperty(ParkingLayer.INDEX_PROPERTY).toInt() }
}

/** Calls [onPan] when a finger starts to drag the map; zooming in place isn't that. */
private class PanListener(private val onPan: () -> Unit) : MapLibreMap.OnMoveListener {
    override fun onMoveBegin(detector: MoveGestureDetector) = onPan()

    override fun onMove(detector: MoveGestureDetector) = Unit

    override fun onMoveEnd(detector: MoveGestureDetector) = Unit
}
