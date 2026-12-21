package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.MapFocus
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.activityClass
import com.bagelorb.dudepark.core.ui.intervalClass
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant

/** The widths of the columns on a screen [widthPx] wide: the time gutter, then the Activity column, then the Track column at the right edge. */
data class TimelineLayout(val widthPx: Float, val gutterPx: Float, val trackPx: Float) {
    val activityStartPx: Float get() = gutterPx
    val trackStartPx: Float get() = widthPx - trackPx
}

/** One thing in the Track column: a loc (start = end) or a stationary period, with its class. */
data class TrackMark(val point: TrackPoint, val startMillis: Long, val endMillis: Long, val activityClass: ActivityClass)

/**
 * The Track column's marks, in time order. A loc is in the class of its matched estimate (the latest one at or before it, at most [maxAge]
 * earlier, the rule of the map's tap card), Unknown without one; a stationary period is in the `intervalClass` of its span.
 */
fun trackMarks(points: List<TrackPoint>, estimates: List<ActivityEstimate>, maxAge: Duration): List<TrackMark> {
    val sorted = estimates.sortedBy { it.time }
    return points.sortedBy { it.time }.map { point ->
        when (point) {
            is TrackPoint.Single ->
                TrackMark(point, point.time.toEpochMilli(), point.time.toEpochMilli(), sorted.matchedTo(point.time, maxAge)?.activityClass() ?: ActivityClass.UNKNOWN)
            is TrackPoint.Stationary ->
                TrackMark(point, point.time.toEpochMilli(), point.endTime.toEpochMilli(), intervalClass(point.time, point.endTime, sorted, maxAge))
        }
    }
}

/**
 * The marks that overlap `[fromMillis, toMillis]`, by binary search. Marks are in time order and don't overlap (a stop's locs are inside
 * the stop), so their ends are in order too.
 */
fun List<TrackMark>.visibleMarks(fromMillis: Long, toMillis: Long): List<TrackMark> {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endMillis >= fromMillis) high = mid else low = mid + 1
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
 * The tap at ([x], [y]): null in the gutter. In the Activity column the estimate covering that time and the nearest loc or stop within
 * [hitRadiusPx] (measured along the time axis); in the Track column only the nearest loc or stop within [hitRadiusPx], whose estimate is added.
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
    if (x < layout.activityStartPx) return null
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
    val estimateTime = if (x >= layout.trackStartPx) mark?.startMillis ?: time else time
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
