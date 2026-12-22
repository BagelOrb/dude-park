package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.core.ui.activityClass
import com.bagelorb.dudepark.core.ui.intervalClass
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Detected
import com.bagelorb.dudepark.domain.labels.DetectedSpan
import java.time.Duration
import java.time.Instant

/*
 * The class detection gives the parts of a track, as the Map draws them and the Timeline counts them. Every list of estimates here
 * must be sorted by time; only the estimates that can reach the interval are looked at, so a long log stays cheap.
 */

/** A stationary period's class: Unknown is never a vote in a region. */
fun stopClass(start: Instant, end: Instant, estimates: List<ActivityEstimate>, maxAge: Duration): ActivityClass =
    intervalClass(start, end, estimates.reaching(start, end, maxAge), maxAge, exclude = REGION_EXCLUDE)

/**
 * The class of the line piece from [from] (the first point's end) to [to] (the second one's start): Unknown across more than
 * [maxGap]; the estimate matched to [to] for an empty interval; else the region class.
 */
fun pieceClass(from: Instant, to: Instant, estimates: List<ActivityEstimate>, maxAge: Duration, maxGap: Duration): ActivityClass = when {
    Duration.between(from, to) > maxGap -> ActivityClass.UNKNOWN
    to <= from -> estimates.matchedAt(to, maxAge)?.activityClass() ?: ActivityClass.UNKNOWN
    else -> intervalClass(from, to, estimates.reaching(from, to, maxAge), maxAge, exclude = REGION_EXCLUDE)
}

/** The latest estimate at or before [time], at most [maxAge] earlier, by binary search. */
fun List<ActivityEstimate>.matchedAt(time: Instant, maxAge: Duration): ActivityEstimate? =
    getOrNull(firstIndexAfter(time) - 1)?.takeIf { it.time >= time.minus(maxAge) }

/**
 * What detection says over time, for [size] points in time order: each stop with its class ([stopClass] is null for a loc) and each
 * piece to the next point with its class; time before the first or after the last point is in no span. The Map and the Timeline
 * both build their spans here.
 */
inline fun spansOfTrack(
    size: Int,
    startMillis: (Int) -> Long,
    endMillis: (Int) -> Long,
    stopClass: (Int) -> ActivityClass?,
    pieceClass: (Int) -> ActivityClass,
): List<DetectedSpan> {
    val spans = ArrayList<DetectedSpan>(size * 2)
    for (i in 0 until size) {
        val end = endMillis(i)
        if (end > startMillis(i)) stopClass(i)?.let { spans += DetectedSpan(startMillis(i), end, it.detected()) }
        if (i + 1 < size && startMillis(i + 1) > end) spans += DetectedSpan(end, startMillis(i + 1), pieceClass(i).detected())
    }
    return spans
}

/** [spansOfTrack] of a detected track. */
fun detectedSpans(points: List<TrackPoint>, estimates: List<ActivityEstimate>, maxAge: Duration, maxGap: Duration): List<DetectedSpan> =
    spansOfTrack(
        points.size,
        startMillis = { points[it].time.toEpochMilli() },
        endMillis = { points[it].endTime.toEpochMilli() },
        stopClass = { i -> (points[i] as? TrackPoint.Stationary)?.let { stopClass(it.time, it.endTime, estimates, maxAge) } },
        pieceClass = { pieceClass(points[it].endTime, points[it + 1].time, estimates, maxAge, maxGap) },
    )

/** When the point ends: a stop's end, a loc's own time. */
val TrackPoint.endTime: Instant get() = if (this is TrackPoint.Stationary) endTime else time

fun ActivityClass.detected() = Detected.valueOf(name)

/** The estimates that can count in `[start, end)`: those no more than [maxAge] before [start] and before [end]. */
private fun List<ActivityEstimate>.reaching(start: Instant, end: Instant, maxAge: Duration): List<ActivityEstimate> {
    val first = firstIndexAfter(start.minus(maxAge).minusNanos(1))
    val last = firstIndexAfter(end)
    return if (first < last) subList(first, last) else emptyList()
}

private fun List<ActivityEstimate>.firstIndexAfter(time: Instant): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].time <= time) low = mid + 1 else high = mid
    }
    return low
}

private val REGION_EXCLUDE = setOf(ActivityClass.UNKNOWN)
