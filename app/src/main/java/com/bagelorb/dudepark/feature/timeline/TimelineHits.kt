package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.track.AnalysedPoint
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint

/**
 * One thing in the Detection lane: a loc (start = end) or a stationary period, with its class. [reachMillis] is the latest end of this and
 * all earlier marks: a Lone loc within a stop's time span comes after the stop and ends before it.
 */
data class TrackMark(
    val point: TrackPoint,
    val startMillis: Long,
    val endMillis: Long,
    val activityClass: ActivityClass,
    val reachMillis: Long = endMillis,
)

/** A stretch of one Move segment in one class. */
data class MoveSpan(val startMillis: Long, val endMillis: Long, val activityClass: ActivityClass)

/**
 * The Moves of the track, oldest first and cut where their class changes: what the Detection lane draws as a spine behind their locs.
 * [pieces] are those between the [points].
 */
fun moveSpans(points: List<AnalysedPoint>, pieces: List<TrackPiece>): List<MoveSpan> {
    val spans = mutableListOf<MoveSpan>()
    var previous: TrackMove? = null
    pieces.forEachIndexed { i, piece ->
        val move = piece.move
        val activityClass = piece.activityClass
        if (move != null && activityClass != null) {
            val end = points[i + 1].point.time.toEpochMilli()
            val last = spans.lastOrNull()?.takeIf { previous == move && it.activityClass == activityClass }
            if (last != null) {
                spans[spans.lastIndex] = last.copy(endMillis = end)
            } else {
                spans += MoveSpan(points[i].point.time.toEpochMilli(), end, activityClass)
            }
        }
        previous = move
    }
    return spans
}

/** The Detection lane's marks of the analysed [points], which are in time order. */
fun trackMarks(points: List<AnalysedPoint>): List<TrackMark> {
    var reach = Long.MIN_VALUE
    return points.map { (point, activityClass) ->
        val end = point.endTime.toEpochMilli()
        reach = maxOf(reach, end)
        TrackMark(point, point.time.toEpochMilli(), end, activityClass, reach)
    }
}

/**
 * The marks that overlap `[fromMillis, toMillis]`, by binary search. Marks are in order of their start and of their reach. A few Lone locs
 * that ended before [fromMillis] can be among them, within a stop that still overlaps.
 */
fun List<TrackMark>.visibleMarks(fromMillis: Long, toMillis: Long): List<TrackMark> {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].reachMillis >= fromMillis) high = mid else low = mid + 1
    }
    val first = low
    high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].startMillis > toMillis) high = mid else low = mid + 1
    }
    return subList(first, low)
}

/**
 * What a tap found: the tapped time, the estimate covering it (or the hit mark's start) and the loc or stop within reach, each possibly
 * null.
 */
data class TimelineHit(val timeMillis: Long, val estimate: ActivityEstimate?, val mark: TrackMark?) {
    /** Where *Show on map* goes: the hit loc, or the mean position of the hit stop, at its start; null when no loc or stop was hit. */
    fun mapFocus(): MapFocus? = when (val point = mark?.point) {
        null -> null
        is TrackPoint.Single -> MapFocus(point.loc.latitude, point.loc.longitude, point.time)
        is TrackPoint.Stationary -> MapFocus(point.latitude, point.longitude, point.time)
    }
}

/**
 * The tap at ([x], [y]): null in the gutter. Outside the Detection lane the estimate covering that time and the nearest loc or stop within
 * [hitRadiusPx] (measured along the time axis); in the Detection lane only the nearest loc or stop within [hitRadiusPx], whose estimate
 * is added.
 */
fun hitTest(
    x: Float,
    y: Float,
    geometry: TimelineGeometry,
    bars: List<EstimateBar>,
    marks: List<TrackMark>,
    hitRadiusPx: Float,
): TimelineHit? {
    val (layout, viewport, heightPx) = geometry
    if (x < layout.gutterPx) return null
    val time = viewport.timeAt(y, heightPx)
    var mark: TrackMark? = null
    var nearest = Float.MAX_VALUE
    for (candidate in marks) {
        val distance = distancePx(y, candidate, viewport, heightPx)
        if (distance <= hitRadiusPx && distance < nearest) {
            mark = candidate
            nearest = distance
        }
    }
    val estimateTime = if (x in layout.detection) mark?.startMillis ?: time else time
    val estimate = bars.visibleIn(estimateTime, estimateTime + 1).firstOrNull()?.estimate
    return TimelineHit(time, estimate, mark)
}

/** How far [y] is from the mark's extent on screen: 0 inside a stationary period, else the distance to its nearer edge. */
private fun distancePx(y: Float, mark: TrackMark, viewport: TimelineViewport, heightPx: Float): Float {
    val top = viewport.yOf(mark.endMillis, heightPx)
    val bottom = viewport.yOf(mark.startMillis, heightPx)
    return when {
        y < top -> top - y
        y > bottom -> y - bottom
        else -> 0f
    }
}

/** The class most of the visible span is in, by the time of the [periods] in it, or null when none is in it. */
fun visibleSummary(viewport: TimelineViewport, periods: List<ActivityPeriod>): ActivityClass? {
    val from = viewport.topMillis - viewport.spanMillis
    val millis = mutableMapOf<ActivityClass, Long>()
    periods.forEach {
        val shared = minOf(it.endMillis, viewport.topMillis) - maxOf(it.startMillis, from)
        if (shared > 0) millis.merge(it.activityClass, shared, Long::plus)
    }
    return ActivityClass.entries.filter { it in millis }.maxByOrNull { millis.getValue(it) }
}
