package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * What the header says about local day [date]: time per detected and per labelled class (classes without time are left out),
 * the distance and the number of stops touching the day. The distance is the straight lines from each track point to the next that
 * start that day, leaving a stop from its position: a Lone loc inside a stop or at its end adds nothing, nor does a step over more
 * than `maxGap` without a loc.
 */
data class DaySummary(
    val date: LocalDate,
    val detected: Map<ActivityClass, Long>,
    val labelled: Map<LabelClass, Long>,
    val distanceMeters: Double,
    val stops: Int,
)

/** A day is from one local midnight to the next, so 23 or 25 hours when the clock changes. [points] are in time order. */
fun daySummary(
    date: LocalDate,
    zone: ZoneId,
    points: List<TrackPoint>,
    spans: List<DetectedSpan>,
    labels: List<Label>,
    maxGap: Duration,
    /** The time range the data is of: labels reach past it, so they are cut to it. */
    window: TimeWindow = TimeWindow(null, null),
): DaySummary {
    val start = startOfDay(date, zone)
    val end = startOfDay(date.plusDays(1), zone)

    fun overlap(from: Long, to: Long) = maxOf(0L, minOf(to, end) - maxOf(from, start))

    val detected = mutableMapOf<ActivityClass, Long>()
    spans.forEach { span ->
        val millis = overlap(span.startMillis, span.endMillis)
        if (millis > 0) detected.merge(span.activityClass, millis, Long::plus)
    }
    val labelled = mutableMapOf<LabelClass, Long>()
    labels.forEach { label ->
        val from = maxOf(label.startMillis, window.fromMillis ?: Long.MIN_VALUE)
        val millis = overlap(from, minOf(label.endMillis, window.toMillis ?: Long.MAX_VALUE))
        if (millis > 0) labelled.merge(label.labelClass, millis, Long::plus)
    }
    val stops = points.count { it is TrackPoint.Stationary && it.time.toEpochMilli() < end && it.endTime.toEpochMilli() > start }
    return DaySummary(date, detected, labelled, distanceFrom(points, start, end, maxGap), stops)
}

/** The distance of the steps from each of [points] to the next that leave within `[start, end)`. */
private fun distanceFrom(points: List<TrackPoint>, start: Long, end: Long, maxGap: Duration): Double {
    var distance = 0.0
    var reach = Instant.MIN // a Lone loc can lie within the stop before it
    var from: TrackPoint? = null // the point that reaches furthest: where the way goes on from
    for (i in 0 until points.size - 1) {
        val point = points[i]
        val to = points[i + 1]
        if (point.endTime > reach) {
            reach = point.endTime
            from = point
        }
        val leaves = reach.toEpochMilli()
        val leavesAnotherDay = leaves < start || leaves >= end
        // Not to a point that lies inside a stop, nor across a recording gap.
        val insideAStop = to.time < reach || to.endTime <= reach
        if (leavesAnotherDay || insideAStop || Duration.between(reach, to.time) > maxGap) continue
        val last = requireNotNull(from)
        distance += distanceMeters(last.latitude, last.longitude, to.latitude, to.longitude)
    }
    return distance
}

private val TrackPoint.latitude: Double get() = when (this) {
    is TrackPoint.Single -> loc.latitude
    is TrackPoint.Stationary -> latitude
}

private val TrackPoint.longitude: Double get() = when (this) {
    is TrackPoint.Single -> loc.longitude
    is TrackPoint.Stationary -> longitude
}

fun startOfDay(date: LocalDate, zone: ZoneId): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

/** The day of the header: that of the time at the top edge; midnight itself still belongs to the day that ends there. */
fun headerDay(topMillis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(topMillis - 1).atZone(zone).toLocalDate()

/** The top edge that shows [date]: its end. */
fun topForDay(date: LocalDate, zone: ZoneId): Long = startOfDay(date.plusDays(1), zone)
