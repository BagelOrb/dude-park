package com.bagelorb.dudepark.feature.timeline

import java.time.Instant
import java.time.ZoneId

/** How far the time scale can be pinched: from 10 minutes to 24 hours per screen height, starting at 6 hours. */
object TimelineSpan {
    const val MIN_MILLIS = 10 * 60_000L
    const val MAX_MILLIS = 24 * 3_600_000L
    const val DEFAULT_MILLIS = 6 * 3_600_000L
}

/** The whole local days the Timeline can show: from [startMillis], the first midnight, to [endMillis], the end of today. */
data class TimelineDays(val startMillis: Long, val todayMillis: Long, val endMillis: Long)

/** From the day of the oldest data (only today without data) to the end of the day of [nowMillis]. */
fun timelineDays(oldestMillis: Long?, nowMillis: Long, zone: ZoneId): TimelineDays {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val first = oldestMillis?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: today
    return TimelineDays(startOfDay(minOf(first, today), zone), startOfDay(today, zone), startOfDay(today.plusDays(1), zone))
}

/**
 * What the Timeline shows: the time at the top edge and how much time fits on the screen's height. Time runs downwards, earliest at the
 * top, as in an agenda. Pure geometry, in epoch millis and pixels. Every move is held to the [TimelineDays].
 */
data class TimelineViewport(val topMillis: Long, val spanMillis: Long) {
    /** The time at the bottom edge. */
    val bottomMillis: Long get() = topMillis + spanMillis

    /** The y of [timeMillis] on a screen [heightPx] tall: 0 at the top edge, [heightPx] at the bottom edge, negative for earlier times. */
    fun yOf(timeMillis: Long, heightPx: Float): Float = (timeMillis - topMillis).toFloat() * heightPx / spanMillis

    /** The time at [yPx]: the inverse of [yOf]. */
    fun timeAt(yPx: Float, heightPx: Float): Long = topMillis + (yPx * spanMillis / heightPx.coerceAtLeast(1f)).toLong()

    /** Dragging by [dyPx] (positive is down, which shows earlier time). */
    fun scrolledBy(dyPx: Float, heightPx: Float, days: TimelineDays): TimelineViewport =
        copy(topMillis = topMillis - (dyPx * spanMillis / heightPx).toLong()).clamped(days)

    /** Pinching by [factor] (above 1 zooms in) around [focalY], the time under which stays put as far as the clamping allows. */
    fun zoomedBy(factor: Float, focalY: Float, heightPx: Float, days: TimelineDays): TimelineViewport {
        val newSpan = (spanMillis / factor).toLong().coerceIn(TimelineSpan.MIN_MILLIS, TimelineSpan.MAX_MILLIS)
        val newTop = timeAt(focalY, heightPx) - (focalY * newSpan / heightPx).toLong()
        return TimelineViewport(newTop, newSpan).clamped(days)
    }

    /**
     * The screen held within [days], but the top may always be today's midnight, so that today can be shown from its start also when it
     * is shorter than the screen (23 hours, when the clock changes).
     */
    fun clamped(days: TimelineDays): TimelineViewport =
        copy(topMillis = topMillis.coerceIn(days.startMillis, maxOf(days.todayMillis, days.endMillis - spanMillis)))

    /** The same zoom with now three quarters down the screen, but showing nothing of the day before: early in the day now is higher up. */
    fun atNow(nowMillis: Long, days: TimelineDays): TimelineViewport =
        copy(topMillis = maxOf(days.todayMillis, nowMillis - spanMillis * 3 / 4)).clamped(days)

    /** The same middle time with [newSpan] on screen; for the zoom chips. */
    fun withSpan(newSpan: Long, days: TimelineDays): TimelineViewport {
        val span = newSpan.coerceIn(TimelineSpan.MIN_MILLIS, TimelineSpan.MAX_MILLIS)
        return TimelineViewport(topMillis + spanMillis / 2 - span / 2, span).clamped(days)
    }

    /** Shows `[fromMillis, toMillis]` in the middle, zooming out only when it doesn't fit with room around it; see [around]. */
    fun showing(fromMillis: Long, toMillis: Long, days: TimelineDays): TimelineViewport {
        val length = toMillis - fromMillis
        val span = maxOf(spanMillis, length + length / 2).coerceAtMost(TimelineSpan.MAX_MILLIS)
        return around(fromMillis, toMillis, span).clamped(days)
    }

    companion object {
        /** [spanMillis] with `[fromMillis, toMillis]` in the middle, or, when that is longer, from a little before its start on. */
        fun around(fromMillis: Long, toMillis: Long, spanMillis: Long): TimelineViewport {
            val length = toMillis - fromMillis
            val before = if (length < spanMillis) (spanMillis - length) / 2 else spanMillis / 20
            return TimelineViewport(fromMillis - before, spanMillis)
        }
    }
}
