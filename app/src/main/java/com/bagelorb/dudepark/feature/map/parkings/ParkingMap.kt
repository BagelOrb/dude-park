package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.feature.map.Basemap
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.CameraPlace
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.NoStreetsIcon
import com.bagelorb.dudepark.feature.map.maplibre.MapHostView
import com.bagelorb.dudepark.feature.map.maplibre.ParkingMapEffects
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapCameraDriver
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapHost

/** What a [ParkingMapState] asks of its map. */
interface ParkingCamera {
    /** The place in the middle of the uncovered map. */
    fun centre(): GeoPoint

    fun execute(move: CameraMove)

    /** Where the camera is; only right once the map [has settled][settle]. */
    val place: CameraPlace

    /** Puts the camera back at a [place]. */
    fun restore(place: CameraPlace)

    /** Ends what the map is still doing by itself after a drag. */
    fun settle()

    /** Zooms so that [meters] fit across the shortest side of the uncovered map, around its middle. */
    fun zoomTo(meters: Double)

    /** Zooms out as far as it takes to have what is within [meters] of the middle of the uncovered map in view; never in. */
    fun zoomOutTo(meters: Double)

    /** Zooms in by [factor] around the middle of the uncovered map. */
    fun zoomBy(factor: Float)
}

/** Lets a screen ask its [ParkingMap] where it looks. Saved with [Saver] it knows where that was [before] the screen was made anew. */
class ParkingMapState(internal var before: GeoPoint? = null, ringMeters: Float? = null) {
    internal var driver: ParkingCamera? = null

    /** The scale in the middle of the map; null until it is loaded. */
    internal var metersPerPx by mutableStateOf<Double?>(null)

    /** The radius that the user gave the accuracy ring; null while they haven't. */
    internal var ringMeters by mutableStateOf(ringMeters)

    /** The [ringMeters] from when the screen was made anew or the map was last sent elsewhere. */
    internal var ringBefore by mutableStateOf(ringMeters)
        private set
    internal var returns by mutableIntStateOf(0)
        private set

    /** What to do when the user drags the map. */
    internal val panListeners = mutableListOf<() -> Unit>()

    /** Whether the user moved or zoomed the map, or had it brought to a place, since it last went to a camera. */
    internal var isMoved = false

    /** Where the user had the map before it was sent away from a target, and that target. */
    private var kept: Pair<CameraTarget, CameraPlace>? = null

    /** The next time that the map is sent to [target], it goes to where it is now instead. */
    internal fun keepPlaceFor(target: CameraTarget?) {
        driver?.settle()
        kept = driver?.let { camera -> target?.let { it to camera.place } }
    }

    /** Sends the map to [target], or to where the user had it when it was last there. */
    internal fun show(target: CameraTarget) {
        val place = kept?.takeIf { it.first == target }?.second
        if (place == null) driver?.execute(CameraMove.Show(target)) else driver?.restore(place)
        if (place != null) kept = null
        isMoved = place != null
    }

    /** What is to be in view, whatever the size of the map, until the user or something else moves it. */
    internal var inView by mutableStateOf(emptyList<GeoPoint>())
        private set

    internal fun onPan() {
        inView = emptyList()
        panListeners.toList().forEach { it() }
    }

    /** The user moved or zoomed the map. */
    internal fun onMove() {
        isMoved = true
        inView = emptyList()
    }

    /** Zooms out until all [points] are in view, around the middle of the uncovered map, which stays where it is. */
    fun bringInView(points: List<GeoPoint>) {
        if (points.isNotEmpty()) driver?.settle() // or a fling would change what is in the middle
        inView = points
    }

    /** Does what [bringInView] asked for, in the map as it is now. */
    internal fun zoomOutToView() {
        val centre = centre() ?: return
        inView.maxOfOrNull { metersBetween(centre.toPlace(), it.toPlace()) }?.let { driver?.zoomOutTo(it) }
    }

    /** The place in the middle of the uncovered map; null until the map is loaded. */
    fun centre(): GeoPoint? = driver?.centre()

    /** Puts [point] in the middle of the uncovered map, at the zoom it has. Nothing happens until the map is loaded. */
    fun centreOn(point: GeoPoint) {
        driver?.execute(CameraMove.Centre(point))
        onMove()
    }

    /** Puts [point] in the middle of the uncovered map, close up. Nothing happens until the map is loaded. */
    fun closeUpOn(point: GeoPoint) {
        driver?.execute(CameraMove.CloseUp(point))
        onMove()
    }

    /**
     * Whoever drags the ring is choosing here, as by dragging the map, so nothing else should move that. The map goes back to [centre]:
     * it can have moved a little before it was clear that the finger is not dragging the map.
     */
    internal fun onRingHeld(centre: GeoPoint?) {
        driver?.settle()
        centre?.let(::centreOn)
        onPan()
    }

    internal fun zoomTo(meters: Double) {
        driver?.zoomTo(meters)
    }

    internal fun zoomBy(factor: Float) {
        driver?.zoomBy(factor)
    }

    /** Back to the camera and the ring that the map was given, away from what the user made of them. */
    fun goBack() {
        before = null
        ringBefore = null
        ringMeters = null
        inView = emptyList()
        returns++
    }

    /** To a camera with [point] in its middle that the map is given now, also if it was given that before and was moved since. */
    internal fun goTo(point: GeoPoint) {
        returns++
        inView = emptyList()
        ringBefore = ringMeters
        before = point // where it is, should the screen be made anew before the map is loaded
    }

    companion object {
        val Saver = listSaver<ParkingMapState, Any?>(
            save = { state ->
                val centre = (state.centre() ?: state.before)?.let { doubleArrayOf(it.latitude, it.longitude) }
                listOf(centre, state.ringMeters, state.kept?.let(::packed))
            },
            // What an earlier version of the app saved can look otherwise.
            restore = { saved ->
                val before = (saved.getOrNull(0) as? DoubleArray)?.let { GeoPoint(it[0], it[1]) }
                val kept = (saved.getOrNull(2) as? DoubleArray)?.let(::unpacked)
                ParkingMapState(before, saved.getOrNull(1) as? Float).also { it.kept = kept }
            },
        )

        private fun packed(kept: Pair<CameraTarget, CameraPlace>): DoubleArray? = with(kept.second) {
            (kept.first as? CameraTarget.Fit)
                ?.let { doubleArrayOf(it.south, it.west, it.north, it.east, latitude, longitude, zoom, bearing, tilt) }
        }

        private fun unpacked(kept: DoubleArray): Pair<CameraTarget, CameraPlace> =
            CameraTarget.Fit(kept[0], kept[1], kept[2], kept[3]) to CameraPlace(kept[4], kept[5], kept[6], kept[7], kept[8])
    }
}

/**
 * A map with [markers], the place the phone was last at ([me]), the [way] of a trip, and any [trips]. It goes to [camera]
 * whenever that or the sheet changes and is the user's in between; [coveredPx] at its bottom are under a sheet. A camera that [follows]
 * something, such as a trip that is still growing, no longer does so once the user has moved the map. While the streets are missing it
 * goes to [cameraWithoutStreets] instead, if there is one.
 */
@Composable
internal fun ParkingMap(
    markers: List<PinMarker>,
    me: GeoPoint?,
    camera: CameraTarget?,
    modifier: Modifier = Modifier,
    state: ParkingMapState = remember { ParkingMapState() },
    coveredPx: Float = 0f,
    way: List<GeoPoint> = emptyList(),
    follows: Any? = null,
    cameraWithoutStreets: CameraTarget? = null,
    trips: List<TripLine> = emptyList(),
    onTrip: (Int) -> Unit = {},
    onTap: (PinMarker) -> Unit = {},
) {
    val host = rememberMapHost()
    val currentMarkers by rememberUpdatedState(markers)
    val currentOnTap by rememberUpdatedState(onTap)
    val currentOnTrip by rememberUpdatedState(onTrip)
    val onMarker = { index: Int -> currentMarkers.getOrNull(index)?.let(currentOnTap) ?: Unit }
    ParkingMapEffects(host, markers, me, way, state::onPan, state::onMove, onMarker, trips) { currentOnTrip(it) }
    val driver = rememberMapCameraDriver(host)
    state.driver = driver
    LaunchedEffect(driver, state) { driver?.watchScale { state.metersPerPx = it } }
    val cameras = remember(driver) { ShownCameras() }
    val withoutStreets = cameraWithoutStreets.takeIf { host.basemap == Basemap.Shown.EMPTY }
    LaunchedEffect(driver, camera, coveredPx, state.returns, follows, withoutStreets) {
        if (driver == null) return@LaunchedEffect
        // Also without anything to look at: the pin one places by hand is in the middle of what is left uncovered.
        driver.setBottomPadding(coveredPx)
        if (camera == null) return@LaunchedEffect
        val wanted = ShownCamera(camera, coveredPx, state.returns, follows)
        cameras.next(wanted, withoutStreets, state.isMoved)?.let {
            state.show(it)
        }
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    // After the camera above, which has a zoom of its own.
    LaunchedEffect(driver, state.inView, size, camera, coveredPx) { state.zoomOutToView() }
    Box(modifier.onSizeChanged { size = it }) {
        MapHostView(host, Modifier.fillMaxSize())
        val aboveSheet = Modifier.align(Alignment.BottomEnd).padding(bottom = with(LocalDensity.current) { coveredPx.toDp() })
        NoStreetsIcon(host.basemap, aboveSheet)
    }
}

/** What a [ParkingMap] was brought to, and why it can have to go there again. */
internal data class ShownCamera(val target: CameraTarget, val coveredPx: Float, val returns: Int, val follows: Any?) {
    /** Whether the map must go here after the [last] one: not when the user [has moved it][isMoved] and only what it follows went on. */
    fun isDueAfter(last: ShownCamera?, isMoved: Boolean): Boolean {
        val isSameFollowed = follows != null && copy(target = last?.target ?: target) == last
        return this != last && !(isMoved && isSameFollowed)
    }
}

/** Which cameras one map goes to, one after the other. */
internal class ShownCameras {
    private var last: ShownCamera? = null

    /** Whether the map went to the camera [without streets][next] that goes with the [last] one. */
    private var isWithoutStreets = false

    /**
     * Where the map goes now that [wanted] is its camera; null when it stays. While there is one [withoutStreets] it goes to that instead,
     * but only once for each [wanted], also when it comes later, unless the user [has moved the map][isMoved]. It stays there when the
     * streets come.
     */
    fun next(wanted: ShownCamera, withoutStreets: CameraTarget?, isMoved: Boolean): CameraTarget? {
        val isDue = wanted.isDueAfter(last, isMoved)
        last = wanted
        if (isDue) isWithoutStreets = false
        return when {
            withoutStreets != null && (isDue || !(isWithoutStreets || isMoved)) -> withoutStreets.also { isWithoutStreets = true }
            isDue -> wanted.target
            else -> null
        }
    }
}
