package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.domain.detection.distanceMeters

/** The selection of a tapped dot: a loc's moment, or a stop's period, with its place. */
fun selectionOf(point: MapPoint): Selection = Selection(
    point.startMillis, point.endMillis, if (point.period == null) SelectionKind.LOC else SelectionKind.STOP,
    point.position.latitude, point.position.longitude,
)

/** The selection of the line piece [index] (between points [index] and [index] + 1): the Move's span within one, else the first one's end to the second one's start. */
fun selectionOfPiece(features: MapFeatures, index: Int): Selection? {
    val piece = features.line.getOrNull(index) ?: return null
    piece.move?.let { return Selection(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), SelectionKind.MOVE) }
    val from = features.points[index]
    val to = features.points[index + 1]
    return Selection(from.endMillis, maxOf(from.endMillis, to.startMillis), SelectionKind.LINE)
}

/** The index of the point nearest to [at], or null when there is none within [maxMeters]. */
fun nearestPointIndex(points: List<MapPoint>, at: GeoPoint, maxMeters: Double = Double.MAX_VALUE): Int? = points.indices
    .map { it to distanceMeters(at.latitude, at.longitude, points[it].position.latitude, points[it].position.longitude) }
    .filter { it.second <= maxMeters }
    .minByOrNull { it.second }?.first

/** The range a long-press drag selects: from the point nearest to the press to the point nearest to the release, in either order. */
fun dragSelection(press: MapPoint, release: MapPoint): Selection =
    Selection(minOf(press.startMillis, release.startMillis), maxOf(press.endMillis, release.endMillis), SelectionKind.RANGE)

/** The range between two moments set with the scrubber handles, in either order. */
fun rangeSelection(a: Long, b: Long): Selection = Selection(minOf(a, b), maxOf(a, b), SelectionKind.RANGE)
