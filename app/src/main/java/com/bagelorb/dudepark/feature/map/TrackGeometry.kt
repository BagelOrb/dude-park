package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.selection.Selection

/** The first and last moment a point stands for: a stationary period's span, or the loc's time twice. */
val MapPoint.startMillis: Long get() = time.toEpochMilli()
val MapPoint.endMillis: Long get() = (period?.endTime ?: time).toEpochMilli()

/** When the track ends: the latest end of any point, which is the last point's unless a Lone loc lies within the stop before it. */
fun List<MapPoint>.reachMillis(): Long = maxOf { it.endMillis }

/**
 * Where the track is at [time]: at a stop or loc, else between two of them in proportion to the time; clamped to the ends. Over an
 * untracked piece it stays where the track stopped. [points] are oldest first.
 */
fun cursorAt(points: List<MapPoint>, time: Long): GeoPoint? = if (points.isEmpty()) null else positionAt(points, time)

/** [cursorAt] for [points] that aren't empty. */
private fun positionAt(points: List<MapPoint>, time: Long): GeoPoint {
    // The last point that has started by [time].
    var low = 0
    var high = points.size
    while (low < high) {
        val middle = (low + high) / 2
        if (points[middle].startMillis <= time) low = middle + 1 else high = middle
    }
    if (low == 0) return points.first().position
    // A Lone loc can lie within the stop before it: while that stop lasts, the track is there.
    var earlier = low - 1
    while (earlier > 0 && points[earlier].isLoneLocBefore(time)) earlier--
    if (points[earlier].period != null && time <= points[earlier].endMillis) return points[earlier].position
    val from = points[low - 1]
    if (time <= from.endMillis || low == points.size || from.untrackedAfter) return from.position
    val to = points[low]
    val share = (time - from.endMillis).toDouble() / (to.startMillis - from.endMillis)
    return GeoPoint(
        from.position.latitude + share * (to.position.latitude - from.position.latitude),
        from.position.longitude + share * (to.position.longitude - from.position.longitude),
    )
}

/** Whether this is a single loc, part of no stop or Move, that lies before [time]. */
private fun MapPoint.isLoneLocBefore(time: Long): Boolean = period == null && move == null && time > endMillis

/**
 * The track from [start] to [end], one path per tracked stretch it shares time with, so that nothing is drawn over an untracked piece:
 * the positions at both ends and every point between; one position when they are the same place.
 */
fun trackSlice(points: List<MapPoint>, start: Long, end: Long): List<List<GeoPoint>> =
    trackedStretches(points).mapNotNull { stretchSlice(it, start, end) }

/** [points] cut after each untracked piece. */
private fun trackedStretches(points: List<MapPoint>): List<List<MapPoint>> {
    val cuts = points.indices.filter { points[it].untrackedAfter }.map { it + 1 }
    return (listOf(0) + cuts).zip(cuts + points.size).map { (from, to) -> points.subList(from, to) }.filter { it.isNotEmpty() }
}

/** The path of the part of [stretch] from [start] to [end]; null without overlap. */
private fun stretchSlice(stretch: List<MapPoint>, start: Long, end: Long): List<GeoPoint>? {
    if (end < stretch.first().startMillis || start > stretch.reachMillis()) return null
    val path = mutableListOf(positionAt(stretch, start))
    stretch.filter { it.startMillis > start && it.startMillis < end }.forEach { path += it.position }
    path += positionAt(stretch, end)
    return path.filterIndexed { i, point -> i == 0 || point != path[i - 1] }
}

/** Where *Zoom to selection* puts the camera; null when the selection has no track. */
fun selectionCamera(points: List<MapPoint>, selection: Selection): CameraTarget? =
    trackSlice(points, selection.startMillis, selection.endMillis).flatten().takeIf { it.isNotEmpty() }?.let(::cameraFor)
