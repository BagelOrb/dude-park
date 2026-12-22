package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.domain.labels.Detected
import com.bagelorb.dudepark.domain.labels.DetectedSpan
import java.time.Duration
import kotlin.math.atan2
import kotlin.math.cos

/**
 * What detection says over time, as the map draws it: each stop with its class, each line piece between two points with its class
 * (Unknown across a recording gap). Time before the first or after the last point is in no span.
 */
fun detectionSpans(features: MapFeatures): List<DetectedSpan> {
    val points = features.points
    val stops = points.filter { it.period != null && it.endMillis > it.startMillis }
        .map { DetectedSpan(it.startMillis, it.endMillis, it.activityClass.detected()) }
    val pieces = features.line.mapIndexedNotNull { i, piece ->
        val from = points[i].endMillis
        val to = points[i + 1].startMillis
        if (to > from) DetectedSpan(from, to, piece.activityClass.detected()) else null
    }
    return (stops + pieces).sortedBy { it.startMillis }
}

private fun ActivityClass.detected() = Detected.valueOf(name)

/** A stretch of time `[startMillis, endMillis)`. */
data class Stretch(val startMillis: Long, val endMillis: Long)

/** The labelled stretches where detection gives another class (Unknown and not covered don't count), joined where they touch. */
fun disagreements(labels: List<Label>, spans: List<DetectedSpan>): List<Stretch> {
    val differing = labels.flatMap { label ->
        spans.filter { it.detected != Detected.UNKNOWN && it.detected.name != label.labelClass.name }.mapNotNull { span ->
            val start = maxOf(label.startMillis, span.startMillis)
            val end = minOf(label.endMillis, span.endMillis)
            if (end > start) Stretch(start, end) else null
        }
    }.sortedBy { it.startMillis }
    val joined = mutableListOf<Stretch>()
    for (stretch in differing) {
        val last = joined.lastOrNull()
        if (last != null && stretch.startMillis <= last.endMillis) {
            joined[joined.lastIndex] = Stretch(last.startMillis, maxOf(last.endMillis, stretch.endMillis))
        } else {
            joined += stretch
        }
    }
    return joined
}

/** How many stops and Moves the window has. A Move is a run of line pieces between stops; a recording gap ends it (until T18 segments the track). */
data class TrackCounts(val stops: Int, val moves: Int)

fun trackCounts(points: List<FixPoint>, maxGap: Duration): TrackCounts {
    var moves = 0
    var inMove = false
    points.zipWithNext { a, b ->
        if (isGap(a, b, maxGap)) {
            inMove = false
        } else {
            // A stop ends the Move before it; a piece leaving a stop starts a new one.
            if (a.period != null) inMove = false
            if (!inMove) moves++
            inMove = true
        }
    }
    return TrackCounts(points.count { it.period != null }, moves)
}

private fun isGap(a: FixPoint, b: FixPoint, maxGap: Duration) = b.startMillis - a.endMillis > maxGap.toMillis()

/**
 * A mark across the line where a stop and a Move meet. [position] is the stop's; [bearingDegrees] (clockwise from north) points away
 * from the stop along the Move's piece, the way the map moves the tick so that the stop's dot doesn't cover it.
 */
data class SegmentTick(val position: GeoPoint, val bearingDegrees: Float, val timeMillis: Long)

fun segmentTicks(points: List<FixPoint>, maxGap: Duration): List<SegmentTick> = points.indices.flatMap { i ->
    val stop = points[i]
    if (stop.period == null) return@flatMap emptyList<SegmentTick>()
    val arriving = points.getOrNull(i - 1)?.takeIf { !isGap(it, stop, maxGap) }
    val leaving = points.getOrNull(i + 1)?.takeIf { !isGap(stop, it, maxGap) }
    listOfNotNull(
        arriving?.let { SegmentTick(stop.position, bearing(stop.position, it.position), stop.startMillis) },
        leaving?.let { SegmentTick(stop.position, bearing(stop.position, it.position), stop.endMillis) },
    )
}

/** The direction from [from] to [to] in degrees clockwise from north (flat earth: the two are close). */
private fun bearing(from: GeoPoint, to: GeoPoint): Float {
    val east = (to.longitude - from.longitude) * cos(Math.toRadians(from.latitude))
    val north = to.latitude - from.latitude
    return ((Math.toDegrees(atan2(east, north)) + 360) % 360).toFloat()
}

/** The piece of track under one label, in the label's class colour. One position when the label lies inside a stop. */
data class LabelBand(val path: List<GeoPoint>, val labelClass: LabelClass)

fun labelBands(points: List<FixPoint>, labels: List<Label>): List<LabelBand> =
    labels.mapNotNull { label ->
        trackSlice(points, label.startMillis, label.endMillis).takeIf { it.isNotEmpty() }?.let { LabelBand(it, label.labelClass) }
    }

/** The paths of the [stretches], for the dashed disagreement border. */
fun stretchPaths(points: List<FixPoint>, stretches: List<Stretch>): List<List<GeoPoint>> =
    stretches.map { trackSlice(points, it.startMillis, it.endMillis) }.filter { it.isNotEmpty() }
