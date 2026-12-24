package com.bagelorb.dudepark.feature.timeline

import kotlin.math.max
import kotlin.math.min

/** How far the time scale can be pinched: from 10 minutes to 24 hours per screen height, starting at 2 hours. */
object TimelineSpan {
    const val MIN_MILLIS = 10 * 60_000L
    const val MAX_MILLIS = 24 * 3_600_000L
    const val DEFAULT_MILLIS = 2 * 3_600_000L
}

/**
 * What the Timeline shows: the time at the top edge and how much time fits on the screen's height. Time runs downwards, newest at the
 * top. Pure geometry, in epoch millis and pixels. Every move clamps the top to `[oldest data + span, now]`, so the bottom edge never goes
 * past the oldest data and the top never past now; when the data is shorter than one screen the top stays at now.
 */
data class TimelineViewport(val topMillis: Long, val spanMillis: Long) {
    /** The y of [timeMillis] on a screen [heightPx] tall: 0 at the top edge, [heightPx] at the bottom edge, negative for newer times. */
    fun yOf(timeMillis: Long, heightPx: Float): Float = (topMillis - timeMillis).toFloat() * heightPx / spanMillis

    /** The time at [yPx]: the inverse of [yOf]. */
    fun timeAt(yPx: Float, heightPx: Float): Long = topMillis - (yPx * spanMillis / heightPx.coerceAtLeast(1f)).toLong()

    /** Dragging by [dyPx] (positive is down, which shows newer time). */
    fun scrolledBy(
        dyPx: Float,
        heightPx: Float,
        oldestMillis: Long?,
        nowMillis: Long,
        firstDayEndMillis: Long = Long.MAX_VALUE,
    ): TimelineViewport =
        copy(topMillis = topMillis + (dyPx * spanMillis / heightPx).toLong()).clamped(oldestMillis, nowMillis, firstDayEndMillis)

    /** Pinching by [factor] (above 1 zooms in) around [focalY], the time under which stays put as far as the clamping allows. */
    fun zoomedBy(
        factor: Float,
        focalY: Float,
        heightPx: Float,
        oldestMillis: Long?,
        nowMillis: Long,
        firstDayEndMillis: Long = Long.MAX_VALUE,
    ): TimelineViewport {
        val newSpan = (spanMillis / factor).toLong().coerceIn(TimelineSpan.MIN_MILLIS, TimelineSpan.MAX_MILLIS)
        val focalTime = timeAt(focalY, heightPx)
        val newTop = focalTime + (focalY * newSpan / heightPx).toLong()
        return TimelineViewport(newTop, newSpan).clamped(oldestMillis, nowMillis, firstDayEndMillis)
    }

    /**
     * The top held to `[oldest data + span, now]`, but never further up than [firstDayEndMillis], the end of the data's first day, so
     * that day can be shown however late in it the data starts.
     */
    fun clamped(oldestMillis: Long?, nowMillis: Long, firstDayEndMillis: Long = Long.MAX_VALUE): TimelineViewport {
        val lowest = if (oldestMillis == null) nowMillis else minOf(nowMillis, oldestMillis + spanMillis, firstDayEndMillis)
        return copy(topMillis = topMillis.coerceIn(lowest, max(lowest, nowMillis)))
    }

    companion object {
        fun initial(nowMillis: Long) = TimelineViewport(nowMillis, TimelineSpan.DEFAULT_MILLIS)
    }
}

/** The same middle time (now stays at the top when it is there) with [newSpan] on screen; for the zoom chips. */
fun TimelineViewport.withSpan(
    newSpan: Long,
    oldestMillis: Long?,
    nowMillis: Long,
    firstDayEndMillis: Long = Long.MAX_VALUE,
): TimelineViewport {
    val top = if (topMillis >= nowMillis) nowMillis else topMillis - spanMillis / 2 + newSpan / 2
    val span = newSpan.coerceIn(TimelineSpan.MIN_MILLIS, TimelineSpan.MAX_MILLIS)
    return TimelineViewport(top, span).clamped(oldestMillis, nowMillis, firstDayEndMillis)
}

/** Shows `[fromMillis, toMillis]` in the middle, zooming out only when it doesn't fit with room around it. */
fun TimelineViewport.showing(
    fromMillis: Long,
    toMillis: Long,
    oldestMillis: Long?,
    nowMillis: Long,
    firstDayEndMillis: Long = Long.MAX_VALUE,
): TimelineViewport {
    val length = toMillis - fromMillis
    val span = maxOf(spanMillis, length + length / 2).coerceAtMost(TimelineSpan.MAX_MILLIS)
    return TimelineViewport((fromMillis + toMillis) / 2 + span / 2, span).clamped(oldestMillis, nowMillis, firstDayEndMillis)
}
