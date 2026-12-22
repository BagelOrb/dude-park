package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.spansOfTrack
import com.bagelorb.dudepark.domain.labels.Stretch
import java.time.Duration
import kotlin.math.atan2
import kotlin.math.cos

/**
 * What detection says over time, as the map draws it: each stop with its class, each line piece between two points with its class
 * (Unknown across a recording gap). Time before the first or after the last point is in no span.
 */
fun detectionSpans(features: MapFeatures): List<DetectedSpan> {
    val points = features.points
    return spansOfTrack(
        points.size,
        startMillis = { points[it].startMillis },
        endMillis = { points[it].endMillis },
        stopClass = { i -> points[i].takeIf { it.period != null }?.activityClass },
        pieceClass = { features.line[it].activityClass },
    )
}

/** How many stops and Move segments the window has. */
data class TrackCounts(val stops: Int, val moves: Int)

fun trackCounts(points: List<MapPoint>): TrackCounts =
    TrackCounts(points.count { it.period != null }, points.mapNotNull { it.move }.distinct().size)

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

/** The piece of track under one label, in the label's class colour. One position when the label lies inside a stop. */
data class LabelBand(val path: List<GeoPoint>, val labelClass: LabelClass)

fun labelBands(points: List<MapPoint>, labels: List<Label>): List<LabelBand> =
    labels.mapNotNull { label ->
        trackSlice(points, label.startMillis, label.endMillis).takeIf { it.isNotEmpty() }?.let { LabelBand(it, label.labelClass) }
    }

/** The paths of the [stretches], for the dashed disagreement border. */
fun stretchPaths(points: List<MapPoint>, stretches: List<Stretch>): List<List<GeoPoint>> =
    stretches.map { trackSlice(points, it.startMillis, it.endMillis) }.filter { it.isNotEmpty() }
