package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.labels.Selection

/** The first and last moment a point stands for: a stationary period's span, or the loc's time twice. */
val FixPoint.startMillis: Long get() = time.toEpochMilli()
val FixPoint.endMillis: Long get() = (period?.endTime ?: time).toEpochMilli()

/** Where the track is at [time]: at a stop or loc, else between two of them in proportion to the time; clamped to the ends. [points] are oldest first. */
fun cursorAt(points: List<FixPoint>, time: Long): GeoPoint? {
    if (points.isEmpty()) return null
    // The last point that has started by [time].
    var low = 0
    var high = points.size
    while (low < high) {
        val middle = (low + high) / 2
        if (points[middle].startMillis <= time) low = middle + 1 else high = middle
    }
    if (low == 0) return points.first().position
    val from = points[low - 1]
    if (time <= from.endMillis || low == points.size) return from.position
    val to = points[low]
    val share = (time - from.endMillis).toDouble() / (to.startMillis - from.endMillis)
    return GeoPoint(
        from.position.latitude + share * (to.position.latitude - from.position.latitude),
        from.position.longitude + share * (to.position.longitude - from.position.longitude),
    )
}

/** The track from [start] to [end] (the positions at both ends and every point between); one position when they are the same place; empty without overlap. */
fun trackSlice(points: List<FixPoint>, start: Long, end: Long): List<GeoPoint> {
    if (points.isEmpty() || end < points.first().startMillis || start > points.last().endMillis) return emptyList()
    val path = mutableListOf(cursorAt(points, start)!!)
    points.filter { it.startMillis > start && it.startMillis < end }.forEach { path += it.position }
    path += cursorAt(points, end)!!
    return path.filterIndexed { i, point -> i == 0 || point != path[i - 1] }
}

/** Where *Zoom to selection* puts the camera; null when the selection has no track. */
fun selectionCamera(points: List<FixPoint>, selection: Selection): CameraTarget? =
    trackSlice(points, selection.startMillis, selection.endMillis).takeIf { it.isNotEmpty() }?.let(::cameraFor)

/** How far up a tapped place must move to stay above what will cover the bottom [covered] pixels of the map; 0 when it is above. */
fun liftAboveSheet(tapY: Float, mapHeight: Float, covered: Float): Float = (tapY - (mapHeight - covered)).coerceAtLeast(0f)
