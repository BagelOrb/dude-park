package com.bagelorb.dudepark.feature.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import com.bagelorb.dudepark.feature.map.maplibre.MapCameraDriver
import com.bagelorb.dudepark.feature.map.maplibre.TAP_RADIUS

/** What the camera's decisions are carried out on: one map. */
interface CameraDriver {
    /** Centres the camera above [px] at the bottom of the map, without moving what is on the screen. */
    fun setBottomPadding(px: Float)

    fun restore(place: CameraPlace)

    /** From now on [save] gets where the camera is, as it moves. */
    fun savePlaces(save: (CameraPlace) -> Unit)

    fun execute(move: CameraMove)
}

/** What one map is given of [camera]: make a new one for a new map, which is first put back where the camera was. */
internal class MapCameraRun(private val driver: CameraDriver, private val camera: MapCamera) {
    /** What the map's camera was last decided from; null for a new map. */
    private var last: CameraInput? = null

    /** Makes the moves decided on for [input], if it is new; [onHandled] gets the decision after its moves. */
    fun update(input: CameraInput, bottomPadding: Float, onHandled: (CameraStep) -> Unit) {
        // The padding first: the place that is restored is the one in the middle of the uncovered map.
        driver.setBottomPadding(bottomPadding)
        if (last == null) {
            camera.place?.let(driver::restore)
            driver.savePlaces { camera.place = it }
        }
        // A change of the padding alone moves nothing else.
        if (last == input) return
        last = input
        val step = camera.next(input)
        step.moves.forEach(driver::execute)
        onHandled(step)
    }
}

/** [MapCameraRun] for [driver]'s map, once it is ready. */
@Composable
internal fun CameraEffect(
    driver: CameraDriver?,
    camera: MapCamera,
    input: CameraInput,
    bottomPadding: Float,
    onHandled: (CameraStep) -> Unit,
) {
    val run = remember(driver, camera) { driver?.let { MapCameraRun(it, camera) } }
    LaunchedEffect(run, bottomPadding, input) { run?.update(input, bottomPadding, onHandled) }
}

/** A tap that selected something; each one is new, also at the same place. */
internal class Tap(val place: GeoPoint)

/** Moves a tapped place clear of the cards, which reach [topCardsBottom] pixels down, and of the sheet, at most [maxSheet] pixels high. */
@Composable
internal fun TapShiftEffect(driver: MapCameraDriver?, lastTap: Tap?, maxSheet: Float, topCardsBottom: () -> Float) {
    val currentDriver by rememberUpdatedState(driver)
    val marginPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    LaunchedEffect(lastTap) {
        val place = lastTap?.place ?: return@LaunchedEffect
        val ready = currentDriver ?: return@LaunchedEffect
        repeat(2) { withFrameNanos {} } // the frame that composes the cards, and the one that has laid them out
        ready.keepClear(place, maxSheet, topCardsBottom(), marginPx)
    }
}
