package com.bagelorb.dudepark.feature.map

import java.time.Duration
import kotlin.math.atan2
import kotlin.math.cos

private fun isGap(a: MapPoint, b: MapPoint, maxGap: Duration) = b.startMillis - a.endMillis > maxGap.toMillis()

/**
 * A mark across the line where the segmentation changes between Stop and Move. [position] is the stop's; [bearingDegrees] (clockwise from
 * north) points away from the stop along the piece next to it, the way the map moves the tick so that the stop's dot doesn't cover it.
 */
data class SegmentTick(val position: GeoPoint, val bearingDegrees: Float, val timeMillis: Long)

fun segmentTicks(points: List<MapPoint>, maxGap: Duration): List<SegmentTick> = points.indices.flatMap { i ->
    val stop = points[i]
    if (stop.period == null) return@flatMap emptyList<SegmentTick>()
    listOfNotNull(
        moveBoundary(points, i, -1, maxGap)?.let { SegmentTick(stop.position, bearing(stop.position, it.position), stop.startMillis) },
        moveBoundary(points, i, 1, maxGap)?.let { SegmentTick(stop.position, bearing(stop.position, it.position), stop.endMillis) },
    )
}

/**
 * The point next to the stop [index] in direction [step] (−1 back, 1 on) if a Move lies that way: the first point that is no Lone loc is a
 * Move's, with no recording gap on the way. Null otherwise.
 */
private fun moveBoundary(points: List<MapPoint>, index: Int, step: Int, maxGap: Duration): MapPoint? {
    var i = index
    var reach = points[index].endMillis // a Lone loc can lie within the stop
    while (true) {
        val next = points.getOrNull(i + step) ?: return null
        val gap = if (step > 0) next.startMillis - reach > maxGap.toMillis() else isGap(next, points[i], maxGap)
        reach = maxOf(reach, next.endMillis)
        if (gap || next.period != null) return null
        if (next.move != null) return points[index + step]
        i += step
    }
}

/** The direction from [from] to [to] in degrees clockwise from north (flat earth: the two are close). */
private fun bearing(from: GeoPoint, to: GeoPoint): Float {
    val east = (to.longitude - from.longitude) * cos(Math.toRadians(from.latitude))
    val north = to.latitude - from.latitude
    return ((Math.toDegrees(atan2(east, north)) + 360) % 360).toFloat()
}
