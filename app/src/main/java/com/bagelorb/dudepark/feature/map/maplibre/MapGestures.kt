package com.bagelorb.dudepark.feature.map.maplibre

import android.annotation.SuppressLint
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.MapFeatures
import com.bagelorb.dudepark.feature.map.MapPoint
import com.bagelorb.dudepark.feature.map.TapResult
import com.bagelorb.dudepark.feature.map.dragSelection
import com.bagelorb.dudepark.feature.map.nearestPointIndex
import com.bagelorb.dudepark.feature.map.tapResult
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** How far from a finger a tap or press still hits, and how far a tapped place is kept from the cards. */
internal val TAP_RADIUS = 24.dp

/**
 * What the fingers on the map do. The callbacks are those of the composition that loaded the map, so they must read what
 * changes when they are called.
 */
class MapGestures(
    /** What is drawn now. */
    val features: () -> MapFeatures?,
    /** A tap hit [TapResult] at the place: that of a tapped dot, else under the finger. */
    val onTap: (TapResult, GeoPoint) -> Unit,
    /** A long press on the track starts a drag selection. */
    val onDragStart: () -> Unit,
    val onDragSelect: (Selection) -> Unit,
    /** The map is moved by hand. */
    val onPan: () -> Unit,
)

internal fun installGestures(mapView: MapView, map: MapLibreMap, radiusPx: Float, gestures: MapGestures) {
    map.addOnMapClickListener { latLng ->
        val hit = queryTap(map, latLng, radiusPx, gestures.features())
        val place = hit.point?.position ?: GeoPoint(latLng.latitude, latLng.longitude)
        gestures.onTap(hit, place)
        hit.consumed
    }
    installDragSelection(mapView, map, radiusPx, { gestures.features()?.points.orEmpty() }, gestures.onDragSelect, gestures.onDragStart)
    map.addOnCameraMoveStartedListener { reason ->
        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) gestures.onPan()
    }
}

/** What is drawn within [radiusPx] of a tap at [latLng]. */
@Suppress("SpreadOperator") // the query takes its layer ids as varargs; one small copy per tap
private fun queryTap(map: MapLibreMap, latLng: LatLng, radiusPx: Float, features: MapFeatures?): TapResult {
    val screen = map.projection.toScreenLocation(latLng)
    val area = RectF(screen.x - radiusPx, screen.y - radiusPx, screen.x + radiusPx, screen.y + radiusPx)
    fun hit(vararg layers: String, property: String, within: RectF = area) =
        map.queryRenderedFeatures(within, *layers).firstOrNull()?.getNumberProperty(property)?.toLong()
    return tapResult(
        features,
        pin = hit(ParkPinLayer.LAYER, property = ParkPinLayer.ID_PROPERTY, within = pinTouchArea(screen, radiusPx)),
        mark = hit(MapLibreAdapter.PARKING_LAYER, property = MapLibreAdapter.ID_PROPERTY),
        dot = { hit(MapLibreAdapter.DOTS_LAYER, property = MapLibreAdapter.INDEX_PROPERTY)?.toInt() },
        line = { hit(*MapLibreAdapter.TAPPABLE_LINE_LAYERS, property = MapLibreAdapter.INDEX_PROPERTY)?.toInt() },
    )
}

/**
 * Where a park pin is hit by a tap at [at]. The pin is wide and high enough with a third of [radiusPx] around it, and nothing under its
 * tip counts: there the stop where the trip ended can be tapped.
 */
internal fun pinTouchArea(at: PointF, radiusPx: Float): RectF = RectF(at.x - radiusPx / 3, at.y, at.x + radiusPx / 3, at.y + radiusPx / 3)

/**
 * Long-press on the track and drag selects from the loc nearest the press to the one nearest the release; the map's gestures are
 * off until the finger lifts, so the drag doesn't pan it.
 */
@SuppressLint("ClickableViewAccessibility") // the listener only watches; the MapView keeps handling its touches
private fun installDragSelection(
    mapView: MapView,
    map: MapLibreMap,
    radiusPx: Float,
    points: () -> List<MapPoint>,
    onSelect: (Selection) -> Unit,
    onStart: () -> Unit,
) {
    var anchor: MapPoint? = null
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
