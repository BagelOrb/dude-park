package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.labels.stopClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.activityClass
import com.bagelorb.dudepark.core.ui.intervalClass
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant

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

/** The stretch of one Move segment, with its class. */
data class MoveSpan(val startMillis: Long, val endMillis: Long, val activityClass: ActivityClass)

/** The Moves among the [marks], oldest first: what the Detection lane draws as a spine behind their locs. */
fun moveSpans(marks: List<TrackMark>): List<MoveSpan> = marks.mapNotNull { mark ->
    (mark.point as? TrackPoint.Single)?.move?.let { MoveSpan(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), mark.activityClass) }
}.distinct()

/**
 * The Detection lane's marks, in time order. A loc of a Move is in the Move's class (`intervalClass` over its span, Unknown never voting).
 * Any other loc is in the class of its matched estimate (the latest one at or before it, at most [maxAge] earlier, the rule of the map's tap
 * card), Unknown without one; a stationary period is in the `intervalClass` of its span.
 */
fun trackMarks(points: List<TrackPoint>, estimates: List<ActivityEstimate>, maxAge: Duration): List<TrackMark> {
    val sorted = estimates.sortedBy { it.time }
    val moveClasses = mutableMapOf<TrackMove, ActivityClass>()
    var reach = Long.MIN_VALUE
    return points.sortedBy { it.time }.map { point ->
        val mark = when (point) {
            is TrackPoint.Single -> {
                val activityClass = point.move?.let { move -> moveClasses.getOrPut(move) { stopClass(move.startTime, move.endTime, sorted, maxAge) } }
                    ?: sorted.matchedTo(point.time, maxAge)?.activityClass() ?: ActivityClass.UNKNOWN
                TrackMark(point, point.time.toEpochMilli(), point.time.toEpochMilli(), activityClass)
            }
            is TrackPoint.Stationary ->
                TrackMark(point, point.time.toEpochMilli(), point.endTime.toEpochMilli(), intervalClass(point.time, point.endTime, sorted, maxAge))
        }
        reach = maxOf(reach, mark.endMillis)
        mark.copy(reachMillis = reach)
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

/** [estimateFor] on estimates sorted by time, by binary search, so thousands of locs stay cheap. */
private fun List<ActivityEstimate>.matchedTo(time: Instant, maxAge: Duration): ActivityEstimate? {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].time <= time) low = mid + 1 else high = mid
    }
    return getOrNull(low - 1)?.takeIf { it.time >= time.minus(maxAge) }
}

/** What a tap found: the tapped time, the estimate covering it (or the hit mark's start) and the loc or stop within reach, each possibly null. */
data class TimelineHit(val timeMillis: Long, val estimate: ActivityEstimate?, val mark: TrackMark?) {
    /** Where *Show on map* goes: the hit loc, or the mean position of the hit stop, at its start; null when no loc or stop was hit. */
    fun mapFocus(): MapFocus? = when (val point = mark?.point) {
        null -> null
        is TrackPoint.Single -> MapFocus(point.fix.latitude, point.fix.longitude, point.time)
        is TrackPoint.Stationary -> MapFocus(point.latitude, point.longitude, point.time)
    }
}

/**
 * The tap at ([x], [y]): null in the gutter. Outside the Detection lane the estimate covering that time and the nearest loc or stop within
 * [hitRadiusPx] (measured along the time axis); in the Detection lane only the nearest loc or stop within [hitRadiusPx], whose estimate is added.
 */
fun hitTest(
    x: Float,
    y: Float,
    layout: TimelineLayout,
    viewport: TimelineViewport,
    heightPx: Float,
    bars: List<EstimateBar>,
    marks: List<TrackMark>,
    hitRadiusPx: Float,
): TimelineHit? {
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

/** The class most of the visible span is in (`intervalClass` over it), or null when no estimate covers any of it. */
fun visibleSummary(viewport: TimelineViewport, bars: List<EstimateBar>, maxAge: Duration): ActivityClass? {
    val from = viewport.topMillis - viewport.spanMillis
    val visible = bars.visibleIn(from, viewport.topMillis)
    if (visible.isEmpty()) return null
    return intervalClass(Instant.ofEpochMilli(from), Instant.ofEpochMilli(viewport.topMillis), visible.map { it.estimate }, maxAge)
}
