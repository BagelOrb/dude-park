package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bagelorb.dudepark.feature.map.CameraMove
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import com.bagelorb.dudepark.feature.map.maplibre.MapHostView
import com.bagelorb.dudepark.feature.map.maplibre.ParkingMapEffects
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapCameraDriver
import com.bagelorb.dudepark.feature.map.maplibre.rememberMapHost

/** What a [ParkingMapState] asks of its map. */
interface ParkingCamera {
    /** The place in the middle of the uncovered map. */
    fun centre(): GeoPoint

    fun execute(move: CameraMove)

    /** Ends what the map is still doing by itself after a drag. */
    fun settle()

    /** Zooms so that [meters] fit across the shortest side of the uncovered map, around its middle. */
    fun zoomTo(meters: Double)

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

    internal fun onPan() = panListeners.toList().forEach { it() }

    /** The place in the middle of the uncovered map; null until the map is loaded. */
    fun centre(): GeoPoint? = driver?.centre()

    /** Puts [point] in the middle of the uncovered map, at the zoom it has. Nothing happens until the map is loaded. */
    fun centreOn(point: GeoPoint) {
        driver?.execute(CameraMove.Centre(point))
        isMoved = true
    }

    /** Puts [point] in the middle of the uncovered map, close up. Nothing happens until the map is loaded. */
    fun closeUpOn(point: GeoPoint) {
        driver?.execute(CameraMove.CloseUp(point))
        isMoved = true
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
        returns++
    }

    /** To a camera with [point] in its middle that the map is given now, also if it was given that before and was moved since. */
    internal fun goTo(point: GeoPoint) {
        returns++
        ringBefore = ringMeters
        before = point // where it is, should the screen be made anew before the map is loaded
    }

    companion object {
        val Saver = listSaver<ParkingMapState, Double>(
            save = { state ->
                (state.centre() ?: state.before)?.let { listOfNotNull(it.latitude, it.longitude, state.ringMeters?.toDouble()) }.orEmpty()
            },
            restore = { ParkingMapState(if (it.isEmpty()) null else GeoPoint(it[0], it[1]), it.getOrNull(2)?.toFloat()) },
        )
    }
}

/**
 * A map with [markers], the place the phone was last at ([me]) and the [way] of a trip. It goes to [camera] whenever that or the sheet
 * changes and is the user's in between; [coveredPx] at its bottom are under a sheet. A camera that [follows] something, such as a trip that
 * is still growing, no longer does so once the user has moved the map.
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
    onTap: (PinMarker) -> Unit = {},
) {
    val host = rememberMapHost()
    val currentMarkers by rememberUpdatedState(markers)
    val currentOnTap by rememberUpdatedState(onTap)
    ParkingMapEffects(host, markers, me, way, state::onPan, onMove = { state.isMoved = true }) { index ->
        currentMarkers.getOrNull(index)?.let(currentOnTap)
    }
    val driver = rememberMapCameraDriver(host)
    state.driver = driver
    LaunchedEffect(driver, state) { driver?.watchScale { state.metersPerPx = it } }
    var shown by remember(driver) { mutableStateOf<ShownCamera?>(null) }
    LaunchedEffect(driver, camera, coveredPx, state.returns, follows) {
        if (driver == null) return@LaunchedEffect
        // Also without anything to look at: the pin one places by hand is in the middle of what is left uncovered.
        driver.setBottomPadding(coveredPx)
        if (camera == null) return@LaunchedEffect
        val wanted = ShownCamera(camera, coveredPx, state.returns, follows)
        if (wanted.isDueAfter(shown, state.isMoved)) {
            driver.execute(CameraMove.Show(camera))
            state.isMoved = false
        }
        shown = wanted
    }
    MapHostView(host, modifier)
}

/** What a [ParkingMap] was brought to, and why it can have to go there again. */
internal data class ShownCamera(val target: CameraTarget, val coveredPx: Float, val returns: Int, val follows: Any?) {
    /** Whether the map must go here after the [last] one: not when the user [has moved it][isMoved] and only what it follows went on. */
    fun isDueAfter(last: ShownCamera?, isMoved: Boolean): Boolean {
        val isSameFollowed = follows != null && copy(target = last?.target ?: target) == last
        return this != last && !(isMoved && isSameFollowed)
    }
}
