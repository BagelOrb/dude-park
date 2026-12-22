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

/**
 * Makes the moves [camera] decides on for [input], once [driver]'s map is ready. A new map is first put back where the camera
 * was. [onHandled] gets each decision after its moves.
 */
@Composable
internal fun CameraEffect(
    driver: MapCameraDriver?,
    camera: MapCamera,
    input: CameraInput,
    bottomPadding: Float,
    onHandled: (CameraStep) -> Unit,
) {
    val given = remember(driver) { Given() }
    LaunchedEffect(driver, bottomPadding, input) {
        val ready = driver ?: return@LaunchedEffect
        // The padding first: the place that is restored is the one in the middle of the uncovered map.
        ready.setBottomPadding(bottomPadding)
        if (given.input == null) {
            camera.place?.let(ready::restore)
            ready.savePlaces { camera.place = it }
        }
        // A change of the padding alone moves nothing else.
        if (given.input == input) return@LaunchedEffect
        given.input = input
        val step = camera.next(input)
        step.moves.forEach(ready::execute)
        onHandled(step)
    }
}

/** What a map's camera was last decided from; null for a new map. */
private class Given(var input: CameraInput? = null)

/** A tap that selected something; each one is new, also at the same place. */
internal class Tap(val place: GeoPoint)

/** Moves a tapped place clear of the cards, which reach [topCardsBottom] pixels down, and of the sheet of [cover]. */
@Composable
internal fun TapShiftEffect(driver: MapCameraDriver?, lastTap: Tap?, cover: SheetCover, topCardsBottom: () -> Float) {
    val currentDriver by rememberUpdatedState(driver)
    val marginPx = with(LocalDensity.current) { TAP_RADIUS.toPx() }
    LaunchedEffect(lastTap) {
        val place = lastTap?.place ?: return@LaunchedEffect
        val ready = currentDriver ?: return@LaunchedEffect
        repeat(2) { withFrameNanos {} } // the frame that composes the cards, and the one that has laid them out
        ready.keepClear(place, cover.covered, topCardsBottom(), marginPx)
    }
}
