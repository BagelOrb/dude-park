package com.bagelorb.dudepark.domain.history

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.Trip
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.place

/**
 * Something the phone did: a [trip], or walking or standing still between trips, which has none. The [way] is from start to end, and one
 * place for standing still.
 */
data class HistoryItem(
    val activityClass: ActivityClass,
    val startMillis: Long,
    val endMillis: Long,
    val way: List<Place>,
    val trip: Trip? = null,
) {
    /** Which one it is. By its end, as the start can still move when more of the log is read. */
    val key: String get() = "$activityClass$endMillis"

    val meters: Double by lazy { way.zipWithNext(::metersBetween).sum() }
}

/**
 * What the [trips], and the walking and standing still in the [periods] between them, come to from [fromMillis] until [toMillis]. A trip
 * is there as a whole when it ends in that time; the rest is cut at both ends, for [joined] to put together.
 */
fun historyItems(
    trips: List<Trip>,
    periods: List<ActivityPeriod>,
    points: List<TrackPoint>,
    fromMillis: Long,
    toMillis: Long,
): List<HistoryItem> {
    fun way(startMillis: Long, endMillis: Long) =
        points.filter { it.endTime.toEpochMilli() >= startMillis && it.time.toEpochMilli() <= endMillis }.map { it.place() }

    val ridden = trips.filter { it.endMillis in fromMillis until toMillis }
        .map { HistoryItem(it.transport.activityClass, it.startMillis, it.endMillis, way(it.startMillis, it.endMillis), it) }
    val between = periods.filter { it.activityClass == ActivityClass.ON_FOOT || it.activityClass == ActivityClass.STILL }
        // Waiting on the way is part of the trip.
        .filter { period -> trips.none { it.startMillis <= period.startMillis && period.endMillis <= it.endMillis } }
        .mapNotNull { period ->
            val start = maxOf(period.startMillis, fromMillis)
            val end = minOf(period.endMillis, toMillis)
            val way = way(start, end).takeIf { start < end && it.isNotEmpty() } ?: return@mapNotNull null
            HistoryItem(period.activityClass, start, end, if (period.activityClass == ActivityClass.STILL) way.take(1) else way)
        }
    return ridden + between
}

/** The [items] with what was cut at one of the [cuts] made whole again, the newest first. */
fun joined(items: List<HistoryItem>, cuts: Set<Long>): List<HistoryItem> {
    val (trips, between) = items.partition { it.trip != null }
    val whole = mutableListOf<HistoryItem>()
    for (item in between.sortedByDescending { it.startMillis }) {
        val later = whole.lastOrNull { it.activityClass == item.activityClass }
        if (later != null && item.endMillis in cuts && later.startMillis == item.endMillis) {
            val way = if (item.activityClass == ActivityClass.STILL) item.way else item.way + later.way
            whole[whole.lastIndexOf(later)] = later.copy(startMillis = item.startMillis, way = way)
        } else {
            whole += item
        }
    }
    return (trips + whole).sortedByDescending { it.startMillis }
}
