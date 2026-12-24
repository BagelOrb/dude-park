package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.track.AnalysedPoint
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.TrackPoint

/** Something a tap can find besides an event: a loc (start = end) or a stationary period, with its class. */
data class TrackMark(
    val point: TrackPoint,
    val startMillis: Long,
    val endMillis: Long,
    val activityClass: ActivityClass,
)

/** The marks of the analysed [points], in their order. */
fun trackMarks(points: List<AnalysedPoint>): List<TrackMark> = points.map { (point, activityClass) ->
    TrackMark(point, point.time.toEpochMilli(), point.endTime.toEpochMilli(), activityClass)
}

/** What a tap found: the tapped time, the estimate covering it, and the event and the loc or stop within reach, each possibly null. */
data class TimelineHit(val timeMillis: Long, val estimate: ActivityEstimate?, val mark: TrackMark?, val event: ActivityPeriod?) {
    /** Where *Show on map* goes: the hit loc, or the mean position of the hit stop, at its start; null when no loc or stop was hit. */
    fun mapFocus(): MapFocus? = when (val point = mark?.point) {
        null -> null
        is TrackPoint.Single -> MapFocus(point.loc.latitude, point.loc.longitude, point.time)
        is TrackPoint.Stationary -> MapFocus(point.latitude, point.longitude, point.time)
    }
}

/**
 * The tap at ([x], [y]): null in the gutter, else the estimate covering that time (none after [nowMillis]), and the nearest event and
 * the nearest loc or stop within [hitRadiusPx], measured along the time axis.
 */
fun hitTest(
    x: Float,
    y: Float,
    geometry: TimelineGeometry,
    data: TimelineData,
    nowMillis: Long,
    hitRadiusPx: Float,
): TimelineHit? {
    if (x < geometry.gutterPx) return null
    val time = geometry.viewport.timeAt(y, geometry.heightPx)
    return TimelineHit(
        time,
        data.estimates.estimateAt(time).takeIf { time <= nowMillis },
        data.marks.nearest(hitRadiusPx) { geometry.distancePx(y, it.startMillis, it.endMillis) },
        data.periods.nearest(hitRadiusPx) { geometry.distancePx(y, it.startMillis, it.endMillis) },
    )
}

private fun <T> List<T>.nearest(withinPx: Float, distancePx: (T) -> Float): T? =
    minByOrNull(distancePx)?.takeIf { distancePx(it) <= withinPx }

/** How far [y] is from a stretch of time on screen: 0 inside it, else the distance to its nearer edge. */
private fun TimelineGeometry.distancePx(y: Float, startMillis: Long, endMillis: Long): Float {
    val top = viewport.yOf(startMillis, heightPx)
    val bottom = viewport.yOf(endMillis, heightPx)
    return when {
        y < top -> top - y
        y > bottom -> y - bottom
        else -> 0f
    }
}

/** The periods that overlap `(fromMillis, toMillis)`, by binary search: the periods are in time order and don't overlap. */
fun List<ActivityPeriod>.visiblePeriods(fromMillis: Long, toMillis: Long): List<ActivityPeriod> {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].endMillis > fromMillis) high = mid else low = mid + 1
    }
    val first = low
    high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].startMillis >= toMillis) high = mid else low = mid + 1
    }
    return subList(first, low)
}

/** The class most of the visible span is in, by the time of the [periods] in it, or null when none is in it. */
fun visibleSummary(viewport: TimelineViewport, periods: List<ActivityPeriod>): ActivityClass? {
    val millis = mutableMapOf<ActivityClass, Long>()
    periods.forEach {
        val shared = minOf(it.endMillis, viewport.bottomMillis) - maxOf(it.startMillis, viewport.topMillis)
        if (shared > 0) millis.merge(it.activityClass, shared, Long::plus)
    }
    return ActivityClass.entries.filter { it in millis }.maxByOrNull { millis.getValue(it) }
}
