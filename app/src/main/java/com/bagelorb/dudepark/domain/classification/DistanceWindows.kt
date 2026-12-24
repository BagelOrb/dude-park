package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.domain.detection.TrackPoint

/**
 * The distance window of each piece: from point [first] to point [last], the earliest and latest points within half of
 * [ClassificationSettings.distanceWindow] of the piece's middle, at least the piece's two ends, and never across an untracked piece or
 * a stop. Linear in the points for points in time order.
 */
internal class DistanceWindows(units: Units, settings: ClassificationSettings) {
    private val points = units.points
    private val pieces = maxOf(0, points.size - 1)
    val first = IntArray(pieces)
    val last = IntArray(pieces)

    init {
        // How far a window can reach from each point, to the earlier and to the later side.
        val earliest = IntArray(points.size)
        for (i in points.indices) {
            val barrier = points[i] is TrackPoint.Stationary || !units.isTrackedPiece(i - 1)
            earliest[i] = if (barrier) i else earliest[i - 1]
        }
        val latest = IntArray(points.size)
        for (i in points.indices.reversed()) {
            val barrier = points[i] is TrackPoint.Stationary || !units.isTrackedPiece(i)
            latest[i] = if (barrier) i else latest[i + 1]
        }
        val half = settings.distanceWindow.toMillis() / 2
        var low = 0
        var high = 0
        for (piece in 0 until pieces) {
            val middle = (units.start[2 * piece + 1] + units.end[2 * piece + 1]) / 2
            while (low < piece && points[low].endTime.toEpochMilli() < middle - half) low++
            while (high + 1 < points.size && points[high + 1].time.toEpochMilli() <= middle + half) high++
            first[piece] = maxOf(low, earliest[piece]).coerceAtMost(piece)
            last[piece] = minOf(high, latest[piece + 1]).coerceAtLeast(piece + 1)
        }
    }
}
