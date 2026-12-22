package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import com.bagelorb.dudepark.domain.detection.distanceMeters

/** The selection of a tapped dot: a loc's moment, or a stop's period, with its place. */
fun selectionOf(point: FixPoint): Selection = Selection(
    point.startMillis, point.endMillis, if (point.period == null) SelectionKind.LOC else SelectionKind.STOP,
    point.position.latitude, point.position.longitude,
)

/** The selection of the line piece [index] (between points [index] and [index] + 1): the first one's end to the second one's start. */
fun selectionOfPiece(points: List<FixPoint>, index: Int): Selection? {
    val from = points.getOrNull(index) ?: return null
    val to = points.getOrNull(index + 1) ?: return null
    return Selection(from.endMillis, maxOf(from.endMillis, to.startMillis), SelectionKind.LINE)
}

/** The index of the point nearest to [at], or null when there is none within [maxMeters]. */
fun nearestPointIndex(points: List<FixPoint>, at: GeoPoint, maxMeters: Double = Double.MAX_VALUE): Int? = points.indices
    .map { it to distanceMeters(at.latitude, at.longitude, points[it].position.latitude, points[it].position.longitude) }
    .filter { it.second <= maxMeters }
    .minByOrNull { it.second }?.first

/** The range a long-press drag selects: from the point nearest to the press to the point nearest to the release, in either order. */
fun dragSelection(press: FixPoint, release: FixPoint): Selection =
    Selection(minOf(press.startMillis, release.startMillis), maxOf(press.endMillis, release.endMillis), SelectionKind.RANGE)

/** The range between two moments set with the scrubber handles, in either order. */
fun rangeSelection(a: Long, b: Long): Selection = Selection(minOf(a, b), maxOf(a, b), SelectionKind.RANGE)

/** Whether a dot (a loc or a stop, `[start, end]`) is inside the selection; everything is while nothing is selected. */
fun dotInSelection(start: Long, end: Long, selection: Selection?): Boolean =
    selection == null || (start <= selection.endMillis && end >= selection.startMillis)

/** Whether a line piece is inside the selection: it must share time with it, not only an end. */
fun pieceInSelection(start: Long, end: Long, selection: Selection?): Boolean =
    selection == null || (start < selection.endMillis && end > selection.startMillis)

/** The opacity of a dot or piece: full inside the selection, [DIMMED_OPACITY] outside it. */
fun selectionOpacity(inside: Boolean): Float = if (inside) 1f else DIMMED_OPACITY

const val DIMMED_OPACITY = 0.25f
