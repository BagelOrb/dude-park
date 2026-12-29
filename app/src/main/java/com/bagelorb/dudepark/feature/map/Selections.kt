package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.domain.detection.distanceMeters

/** The selection of a tapped dot: a loc's moment, or a stop's period, with its place. */
fun selectionOf(point: MapPoint): Selection = Selection(
    point.startMillis, point.endMillis, if (point.period == null) SelectionKind.LOC else SelectionKind.STOP,
    point.position.latitude, point.position.longitude, accuracyMeters = point.accuracyMeters,
)

/** The dot the tap card is about: that of a selected loc or stop, which a growing stop stays; null for any other selection. */
fun selectedPoint(points: List<MapPoint>, selection: Selection?): MapPoint? {
    if (selection == null || (selection.kind != SelectionKind.LOC && selection.kind != SelectionKind.STOP)) return null
    val stop = selection.kind == SelectionKind.STOP
    return points.firstOrNull { it.startMillis == selection.startMillis && (it.period != null) == stop }
}

/** The parking mark that was tapped: its [id], which only means something in the log it was tapped in ([log], see [logTag]). */
data class TappedMark(val id: Long, val log: Int)

/** A saveable stand-in for a log's key: each opened export has its own, and the user's own log is 0. */
fun logTag(log: Any?): Int = log?.hashCode() ?: 0

/** The mark of the parking card: the [tapped] one, as long as the log it was tapped in is viewed. */
fun shownMark(marks: List<ParkingMark>, tapped: TappedMark?, log: Any?): ParkingMark? =
    tapped?.takeIf { it.log == logTag(log) }?.let { mark -> marks.firstOrNull { it.id == mark.id } }

/** What a tap on the map hit: the id of a park [pin] or a parking [mark], or the [point] of a dot, and what the tap selects. */
data class TapResult(
    val pin: Long? = null,
    val mark: Long? = null,
    val point: MapPoint? = null,
    val selection: Selection? = null,
) {
    /** Whether the tap was for something on the map. */
    val consumed: Boolean get() = pin != null || mark != null || selection != null
}

/**
 * A park [pin] wins over a parking [mark], that over a [dot] (an index in the points of [features]), and a dot over a [line] (an
 * index in its pieces).
 * [dot] and [line] are only asked for when nothing before them was hit.
 */
fun tapResult(features: MapFeatures?, pin: Long?, mark: Long?, dot: () -> Int?, line: () -> Int?): TapResult {
    if (pin != null) return TapResult(pin = pin)
    if (mark != null) return TapResult(mark = mark)
    val dotIndex = dot()
    if (dotIndex != null) {
        val point = features?.points?.getOrNull(dotIndex)
        return TapResult(point = point, selection = point?.let(::selectionOf))
    }
    val piece = line()
    return TapResult(selection = if (piece == null || features == null) null else selectionOfPiece(features, piece))
}

/**
 * The selection of the line piece [index] (between points [index] and [index] + 1): the Move's span within one, else the first one's end
 * to the second one's start.
 */
fun selectionOfPiece(features: MapFeatures, index: Int): Selection? {
    val piece = features.line.getOrNull(index) ?: return null
    val start = features.points[index].endMillis
    val end = maxOf(start, features.points[index + 1].startMillis)
    val tapped = (start + end) / 2
    return when (val move = piece.move) {
        null -> Selection(start, end, SelectionKind.LINE, tappedMillis = tapped)
        else -> Selection(move.startTime.toEpochMilli(), move.endTime.toEpochMilli(), SelectionKind.MOVE, tappedMillis = tapped)
    }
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
