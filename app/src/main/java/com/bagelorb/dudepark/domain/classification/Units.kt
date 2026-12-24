package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.domain.detection.TrackPoint

/**
 * The track as a chain of units, points and pieces in turn: unit `2i` is point i (a dot or a stop), unit `2i + 1` the piece after it.
 * The units don't overlap and follow each other in time: a loc within the stop before it sits at that stop's end. A piece longer than
 * [ClassificationSettings.maxGap] is untracked.
 */
internal class Units(val points: List<TrackPoint>, settings: ClassificationSettings) {
    val count = maxOf(0, 2 * points.size - 1)

    /** Epoch milliseconds. */
    val start = LongArray(count)
    val end = LongArray(count)
    private val tracked = BooleanArray(count) { true }

    init {
        var reach = Long.MIN_VALUE
        val maxGap = settings.maxGap.toMillis()
        points.forEachIndexed { i, point ->
            val unit = 2 * i
            if (i > 0) {
                val from = reach
                val to = maxOf(point.time.toEpochMilli(), from)
                start[unit - 1] = from
                end[unit - 1] = to
                tracked[unit - 1] = to - from <= maxGap
            }
            start[unit] = maxOf(point.time.toEpochMilli(), reach)
            end[unit] = maxOf(point.endTime.toEpochMilli(), reach)
            reach = end[unit]
        }
    }

    fun isTracked(unit: Int): Boolean = tracked[unit]

    /** Whether there is a piece before or after point [i] that is tracked. */
    fun hasTrackedPiece(i: Int): Boolean = isTrackedPiece(i - 1) || isTrackedPiece(i)

    /** Whether there is a piece after point [i], and it is tracked. */
    fun isTrackedPiece(i: Int): Boolean = i >= 0 && i < points.size - 1 && tracked[2 * i + 1]

    fun duration(unit: Int): Long = end[unit] - start[unit]
}
