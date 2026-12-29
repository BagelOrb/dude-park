package com.bagelorb.dudepark.feature.map.parkings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.bagelorb.dudepark.R
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.feature.map.CameraTarget
import com.bagelorb.dudepark.feature.map.GeoPoint
import kotlin.math.roundToInt

/**
 * How accurate a place is that the user points out: [startMeters] until they drag the ring, which stays in [range]. Letting go of it makes
 * the map [viewRatio] times its radius wide.
 */
data class RingRules(val startMeters: Float, val range: ClosedFloatingPointRange<Float>, val viewRatio: Double) {
    /** How accurate [parking] is; where that is not known, as one that is pointed out. */
    fun accuracyOf(parking: Parking): Float = parking.place.accuracyMeters ?: startMeters
}

fun ringRulesOf(settings: Settings): RingRules {
    val def = settings.spec.def(SettingKeys.PINS_HAND_ACCURACY_METERS.name)
    val range = checkNotNull(def.min).toFloat()..checkNotNull(def.max).toFloat()
    return RingRules(settings[SettingKeys.PINS_HAND_ACCURACY_METERS].toFloat(), range, settings[SettingKeys.PINS_RING_VIEW_RATIO])
}

/** The ring on one [map], which starts by the [rules] until it is dragged. */
internal data class RingOnMap(val map: ParkingMapState, val rules: RingRules) {
    var meters: Float
        get() = map.ringMeters ?: rules.startMeters
        set(value) {
            map.ringMeters = value.roundToInt().toFloat().coerceIn(rules.range)
        }

    /** How wide a map that goes close up must be to have the whole ring in view; this stays the same while it is dragged. */
    val beginMeters: Double get() = (map.ringBefore ?: rules.startMeters) * rules.viewRatio

    /** Null until the map is loaded. */
    val radiusPx: Float? get() = map.metersPerPx?.let { (meters / it).toFloat() }

    /** The place under the pin, as accurate as the ring says; null until the map is loaded. */
    fun place(): Place? = map.centre()?.let { Place(it.latitude, it.longitude, meters) }
}

/** The ring around the middle of the map with how many metres it is; nothing while it is too small to see. */
@Composable
internal fun AccuracyRing(ring: RingOnMap, modifier: Modifier = Modifier) {
    val radius = ring.radiusPx ?: return
    if (radius < with(LocalDensity.current) { MIN_RADIUS.toPx() }) return
    val color = MaterialTheme.colorScheme.primary
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(color, radius, alpha = FILL_ALPHA)
            drawCircle(color, radius, style = Stroke(LINE_WIDTH.toPx()))
            // A knob to hold it by; it can be dragged anywhere.
            val knob = center + Offset(radius, 0f)
            drawCircle(Color.White, KNOB_RADIUS.toPx(), knob)
            drawCircle(color, KNOB_RADIUS.toPx(), knob, style = Stroke(LINE_WIDTH.toPx()))
        }
        val labelBelow = with(LocalDensity.current) { LABEL_BELOW.toPx() }
        Surface(Modifier.offset { IntOffset(0, (radius + labelBelow).roundToInt()) }, RoundedCornerShape(8.dp)) {
            Text(
                stringResource(R.string.gps_accuracy, ring.meters),
                Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/**
 * Lets a finger drag the [ring] wider and narrower instead of the map below it: put it on the map itself. A tap on the ring and all
 * other touches are the map's, as there can be a pin below it. Without a ring nothing changes.
 */
internal fun Modifier.dragsRing(ring: RingOnMap?): Modifier = if (ring == null) {
    this
} else {
    pointerInput(ring) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val radius = ring.radiusPx ?: return@awaitEachGesture
            val from = distanceToCentre(down.position)
            if (radius < MIN_RADIUS.toPx() || !isOnRing(from, radius, REACH.toPx())) return@awaitEachGesture
            val centre = ring.map.centre()
            if (!becomesDrag(down)) return@awaitEachGesture
            ring.map.onRingHeld(centre)
            val before = ring.map.ringMeters
            val isLifted = drag(down.id) { distance ->
                ring.meters = ((distance - from + radius) * checkNotNull(ring.map.metersPerPx)).toFloat()
            }
            if (isLifted) {
                ring.map.zoomTo(ring.meters * ring.rules.viewRatio)
            } else {
                ring.map.ringMeters = before
                pinch(ring.map::zoomBy)
            }
        }
    }
}

/**
 * Whether the finger that went [down] goes anywhere, before it is lifted or a second one comes down. The map gets all of it until then,
 * and a cancel once the first event is consumed.
 */
private suspend fun AwaitPointerEventScope.becomesDrag(down: PointerInputChange): Boolean {
    while (true) {
        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
        val change = changes.singleOrNull()?.takeIf { it.id == down.id && it.pressed } ?: return false
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
            change.consume()
            return true
        }
    }
}

private fun AwaitPointerEventScope.distanceToCentre(position: Offset): Float =
    (position - Offset(size.width / 2f, size.height / 2f)).getDistance()

/** Follows the [finger] with its distance to the centre until it is lifted; false when a second one came down, which makes it a pinch. */
private suspend fun AwaitPointerEventScope.drag(finger: PointerId, onDistance: (Float) -> Unit): Boolean {
    onDistance(distanceToCentre(currentEvent.changes.first { it.id == finger }.position))
    while (true) {
        val changes = awaitPointerEvent(PointerEventPass.Initial).changes
        changes.forEach { it.consume() }
        if (changes.count { it.pressed } > 1) return false
        val change = changes.firstOrNull { it.id == finger && it.pressed } ?: return true
        onDistance(distanceToCentre(change.position))
    }
}

/** The map no longer has the first finger, so it can't do this by itself. Until all fingers are lifted. */
private suspend fun AwaitPointerEventScope.pinch(onZoom: (Float) -> Unit) {
    do {
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val zoom = event.calculateZoom()
        event.changes.forEach { it.consume() }
        if (zoom != 1f) onZoom(zoom)
    } while (event.changes.any { it.pressed })
}

/** Whether a touch at [distance] from the middle takes a ring of [radius] and not the map; less far inwards when the ring is small. */
internal fun isOnRing(distance: Float, radius: Float, reach: Float): Boolean =
    distance >= radius - minOf(reach, radius / 2) && distance <= radius + reach

/** A smaller ring is not there: the map is too far out for it. */
private val MIN_RADIUS = 8.dp
private val REACH = 24.dp
private val KNOB_RADIUS = 7.dp
private val LINE_WIDTH = 2.dp
private val LABEL_BELOW = 20.dp
private const val FILL_ALPHA = 0.15f
