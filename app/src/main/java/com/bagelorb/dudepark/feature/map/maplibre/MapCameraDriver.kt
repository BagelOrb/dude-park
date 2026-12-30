package com.bagelorb.dudepark.feature.map.maplibre

import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.bagelorb.dudepark.feature.map.CameraDriver
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.CameraPlace
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.centreY
import com.bagelorb.dudepark.feature.map.fitMargin
import com.bagelorb.dudepark.feature.map.parkings.ParkingCamera
import com.bagelorb.dudepark.feature.map.tapShift
import kotlin.math.log2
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
    return remember(map, ready) {
        if (map != null && ready) MapCameraDriver(map, host.view).also { host.beforePause = it::saveWhereItIs } else null
    }
}

/**
 * The only code that moves the camera by itself, always at once (never an animation). MapLibre keeps the camera padding it was
 * given, also over later moves to a point. Main thread only.
 */
class MapCameraDriver internal constructor(private val map: MapLibreMap, private val view: MapView) :
    CameraDriver,
    ParkingCamera {
    private var bottomPadding = 0f
    private var onPlace: ((CameraPlace) -> Unit)? = null
    private var onScale: (Double) -> Unit = {}

    // What is on the screen doesn't move (a drag may be going on): the camera's target becomes what is already at the new centre.
    override fun setBottomPadding(px: Float) {
        bottomPadding = px
        if ((map.cameraPosition.padding?.getOrNull(3) ?: 0.0) == px.toDouble()) return
        val target = atCentre(px)
        move(CameraUpdateFactory.newLatLngPadding(target, 0.0, 0.0, 0.0, px.toDouble()))
    }

    // Above the padding set before.
    override fun restore(place: CameraPlace) {
        val position = CameraPosition.Builder()
            .target(LatLng(place.latitude, place.longitude))
            .zoom(place.zoom)
            .bearing(place.bearing)
            .tilt(place.tilt)
            .build() // without a padding, so the one that is set stays
        move(CameraUpdateFactory.newCameraPosition(position))
    }

    // After each move of this driver and whenever the map comes to rest.
    override fun savePlaces(save: (CameraPlace) -> Unit) {
        onPlace = save
        map.addOnCameraIdleListener(::report)
    }

    /**
     * Saves the view that is on the screen, ending a fling: the map is about to be left, and it may not come to rest before it is
     * destroyed. Until a move or rest, `cameraPosition` can be older than the screen, so this moves to where the map is.
     */
    fun saveWhereItIs() {
        if (onPlace != null) move(CameraUpdateFactory.newLatLng(atCentre(bottomPadding)))
    }

    /** Tells [onScale] how many metres a pixel in the middle is, now and whenever that may have changed. */
    fun watchScale(onScale: (Double) -> Unit) {
        this.onScale = onScale
        map.addOnCameraMoveListener { reportScale() }
        map.addOnCameraIdleListener { reportScale() }
        reportScale()
    }

    override fun settle() = move(CameraUpdateFactory.newLatLng(atCentre(bottomPadding)))

    override fun zoomTo(meters: Double) {
        val across = minOf(view.width.toFloat(), view.height - bottomPadding)
        if (across > 0f) zoomIn(metersPerPx() * across / meters)
    }

    // By the zoom alone, as the place in the middle can't be asked while the map is being resized.
    override fun zoomOutTo(meters: Double) {
        val margin = fitMargin(view.width.toFloat(), view.height.toFloat(), bottomPadding, FIT_PADDING_PX)
        val radius = minOf(view.width.toFloat(), view.height - bottomPadding) / 2 - margin
        val factor = metersPerPx() * radius / meters
        if (radius > 0f && factor < 1) move(CameraUpdateFactory.zoomBy(log2(factor)))
    }

    override fun zoomBy(factor: Float) = zoomIn(factor.toDouble())

    /** One zoom level is twice as large. */
    private fun zoomIn(factor: Double) =
        move(CameraUpdateFactory.newLatLngZoom(atCentre(bottomPadding), map.cameraPosition.zoom + log2(factor)))

    private fun metersPerPx(): Double {
        val y = centreY(view.height.toFloat(), bottomPadding)
        val right = map.projection.fromScreenLocation(PointF(view.width.toFloat(), y))
        return atCentre(bottomPadding).distanceTo(right) / (view.width / 2f)
    }

    private fun reportScale() = onScale(metersPerPx())

    /** The place in the middle of what the padding leaves of the map. */
    override fun centre(): GeoPoint = atCentre(bottomPadding).let { GeoPoint(it.latitude, it.longitude) }

    override val place: CameraPlace
        get() = with(map.cameraPosition) {
            val centre = atCentre(bottomPadding)
            CameraPlace(centre.latitude, centre.longitude, zoom, bearing, tilt)
        }

    override fun execute(move: CameraMove): Unit = when (move) {
        is CameraMove.Show -> show(move.target)
        is CameraMove.Centre -> move(CameraUpdateFactory.newLatLng(LatLng(move.on.latitude, move.on.longitude)))
        is CameraMove.CloseUp -> {
            val zoom = maxOf(map.cameraPosition.zoom, SINGLE_POINT_ZOOM)
            move(CameraUpdateFactory.newLatLngZoom(LatLng(move.on.latitude, move.on.longitude), zoom))
        }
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
            is CameraTarget.Single -> {
                move(CameraUpdateFactory.newLatLngZoom(LatLng(target.point.latitude, target.point.longitude), SINGLE_POINT_ZOOM))
                if (metersPerPx() * minOf(view.width.toFloat(), view.height - bottomPadding) < target.minMeters) zoomTo(target.minMeters)
            }
            is CameraTarget.Fit -> {
                val margin = fitMargin(view.width.toFloat(), view.height.toFloat(), bottomPadding, FIT_PADDING_PX)
                val bounds = LatLngBounds.from(target.north, target.east, target.south, target.west)
                move(CameraUpdateFactory.newLatLngBounds(bounds, margin, margin, margin, margin + bottomPadding.toInt()))
                move(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, bottomPadding.toDouble()))
            }
        }
    }

    /** The place in the middle of the map above [padding]. */
    private fun atCentre(padding: Float): LatLng =
        map.projection.fromScreenLocation(PointF(view.width / 2f, centreY(view.height.toFloat(), padding)))

    private fun move(update: CameraUpdate) {
        map.moveCamera(update)
        report()
        reportScale()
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
