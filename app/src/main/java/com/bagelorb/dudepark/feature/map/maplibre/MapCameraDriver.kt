package com.bagelorb.dudepark.feature.map.maplibre

import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.CameraPlace
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.centreY
import com.bagelorb.dudepark.feature.map.fitMargin
import com.bagelorb.dudepark.feature.map.tapShift
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

/** The driver of [host]'s map, once its style is loaded and the view has a size (a fit before that would be lost). */
@Composable
fun rememberMapCameraDriver(host: MapHost): MapCameraDriver? {
    val map = host.map
    val ready = host.style != null && host.laidOut
    return remember(map, ready) { if (map != null && ready) MapCameraDriver(map, host.view) else null }
}

/**
 * The only code that moves the camera by itself, always at once (never an animation). MapLibre keeps the camera padding it was
 * given, also over later moves to a point. Main thread only.
 */
class MapCameraDriver internal constructor(private val map: MapLibreMap, private val view: MapView) {
    private var bottomPadding = 0f
    private var onPlace: ((CameraPlace) -> Unit)? = null

    /**
     * Centres the camera above [px] at the bottom of the map. What is on the screen doesn't move (a drag may be going on): the
     * camera's target becomes what is already at the new centre.
     */
    fun setBottomPadding(px: Float) {
        bottomPadding = px
        if ((map.cameraPosition.padding?.getOrNull(3) ?: 0.0) == px.toDouble()) return
        val centre = PointF(view.width / 2f, centreY(view.height.toFloat(), px))
        val target = map.projection.fromScreenLocation(centre)
        move(CameraUpdateFactory.newLatLngPadding(target, 0.0, 0.0, 0.0, px.toDouble()))
    }

    /** Puts the camera back at [place], above the padding set before. */
    fun restore(place: CameraPlace) {
        val position = CameraPosition.Builder()
            .target(LatLng(place.latitude, place.longitude))
            .zoom(place.zoom)
            .bearing(place.bearing)
            .tilt(place.tilt)
            .build() // without a padding, so the one that is set stays
        move(CameraUpdateFactory.newCameraPosition(position))
    }

    /** From now on [save] gets where the camera is, after each move of this driver and whenever the map comes to rest. */
    fun savePlaces(save: (CameraPlace) -> Unit) {
        onPlace = save
        map.addOnCameraIdleListener(::report)
    }

    fun execute(move: CameraMove) = when (move) {
        is CameraMove.Show -> show(move.target)
        is CameraMove.Centre -> move(CameraUpdateFactory.newLatLng(LatLng(move.on.latitude, move.on.longitude)))
    }

    /**
     * Moves [at] clear of the cards, which reach [topCovered] pixels down, and of the sheet, which covers the bottom [covered], by
     * [margin] (see [tapShift]).
     */
    fun keepClear(at: GeoPoint, covered: Float, topCovered: Float, margin: Float) {
        val height = view.height.toFloat()
        val y = map.projection.toScreenLocation(LatLng(at.latitude, at.longitude)).y
        val shift = tapShift(y, height, covered, topCovered, margin)
        if (shift == 0f) return
        val centre = PointF(view.width / 2f, centreY(height, bottomPadding) + shift)
        move(CameraUpdateFactory.newLatLng(map.projection.fromScreenLocation(centre)))
    }

    // A move to a point keeps the padding the map already has; a fit would leave its margins behind, so the padding is set again.
    private fun show(target: CameraTarget) {
        when (target) {
            CameraTarget.Default -> move(CameraUpdateFactory.newLatLngZoom(DEFAULT_CENTER, DEFAULT_ZOOM))
            is CameraTarget.Single ->
                move(CameraUpdateFactory.newLatLngZoom(LatLng(target.point.latitude, target.point.longitude), SINGLE_POINT_ZOOM))
            is CameraTarget.Fit -> {
                val margin = fitMargin(view.width.toFloat(), view.height.toFloat(), bottomPadding, FIT_PADDING_PX)
                val bounds = LatLngBounds.from(target.north, target.east, target.south, target.west)
                move(CameraUpdateFactory.newLatLngBounds(bounds, margin, margin, margin, margin + bottomPadding.toInt()))
                move(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, bottomPadding.toDouble()))
            }
        }
    }

    private fun move(update: CameraUpdate) {
        map.moveCamera(update)
        report()
    }

    private fun report() {
        val save = onPlace ?: return
        val position = map.cameraPosition
        val target = position.target ?: return
        save(CameraPlace(target.latitude, target.longitude, position.zoom, position.bearing, position.tilt))
    }
}

private const val DEFAULT_ZOOM = 6.0

/** The empty map shows the Netherlands. */
private val DEFAULT_CENTER = LatLng(52.1, 5.3)

/** Zoom for a camera on one place. */
private const val SINGLE_POINT_ZOOM = 16.0

/** The margin around a fitted track, where the map has room for it. */
private const val FIT_PADDING_PX = 120
