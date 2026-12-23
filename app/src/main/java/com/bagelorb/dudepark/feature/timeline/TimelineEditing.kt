package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.domain.labels.LabelEdits
import kotlin.math.abs

/** What a drag starting on the Timeline takes hold of. */
sealed interface DragTarget {
    data object SelectionStart : DragTarget

    data object SelectionEnd : DragTarget

    data class LabelEdge(val label: Label, val atStart: Boolean) : DragTarget

    /** Where [before] ends and [after] starts: dragging it moves both and keeps them apart. */
    data class Boundary(val before: Label, val after: Label) : DragTarget

    /** [timeMillis] held to what keeps every label at least [LabelEdits.MIN_LENGTH_MILLIS] long. */
    fun clamp(timeMillis: Long): Long = when (this) {
        SelectionStart, SelectionEnd -> timeMillis
        is LabelEdge ->
            if (atStart) {
                minOf(timeMillis, label.endMillis - LabelEdits.MIN_LENGTH_MILLIS)
            } else {
                maxOf(timeMillis, label.startMillis + LabelEdits.MIN_LENGTH_MILLIS)
            }
        is Boundary ->
            timeMillis.coerceIn(before.startMillis + LabelEdits.MIN_LENGTH_MILLIS, after.endMillis - LabelEdits.MIN_LENGTH_MILLIS)
    }

    /** Whether dragging this moves where [label] starts. */
    fun movesStartOf(label: Label): Boolean = when (this) {
        SelectionStart, SelectionEnd -> false
        is LabelEdge -> atStart && this.label.id == label.id
        is Boundary -> after.id == label.id
    }

    fun movesEndOf(label: Label): Boolean = when (this) {
        SelectionStart, SelectionEnd -> false
        is LabelEdge -> !atStart && this.label.id == label.id
        is Boundary -> before.id == label.id
    }
}

/**
 * What a drag from ([x], [y]) takes hold of, within [reachPx] along the time axis: in the Labels lane an edge of the selected label (a
 * boundary when another label touches it), else an edge of the selection; null to leave the drag to scrolling. While [readOnly] no
 * label edge can be taken.
 */
fun dragTargetAt(
    x: Float,
    y: Float,
    geometry: TimelineGeometry,
    selection: Selection?,
    labels: List<Label>,
    reachPx: Float,
    readOnly: Boolean = false,
): DragTarget? {
    if (selection == null || x < geometry.layout.gutterPx) return null
    val label = if (!readOnly && x in geometry.layout.labels) LabelEdits.selectedLabel(labels, selection.startMillis) else null
    return label?.let { labelEdgeAt(y, geometry, it, labels, reachPx) } ?: selectionHandleAt(y, geometry, selection, reachPx)
}

/** The edge of [label] within [reachPx] of [y], the nearer one: a boundary when another of [labels] touches it there. */
private fun labelEdgeAt(y: Float, geometry: TimelineGeometry, label: Label, labels: List<Label>, reachPx: Float): DragTarget? {
    val toEnd = abs(geometry.viewport.yOf(label.endMillis, geometry.heightPx) - y)
    val toStart = abs(geometry.viewport.yOf(label.startMillis, geometry.heightPx) - y)
    return when {
        minOf(toEnd, toStart) > reachPx -> null
        toEnd <= toStart ->
            labels.firstOrNull { it.startMillis == label.endMillis }?.let { DragTarget.Boundary(label, it) }
                ?: DragTarget.LabelEdge(label, atStart = false)
        else ->
            labels.firstOrNull { it.endMillis == label.startMillis }?.let { DragTarget.Boundary(it, label) }
                ?: DragTarget.LabelEdge(label, atStart = true)
    }
}

/** The end of [selection] within [reachPx] of [y], the nearer one. */
private fun selectionHandleAt(y: Float, geometry: TimelineGeometry, selection: Selection, reachPx: Float): DragTarget? {
    val toStart = abs(geometry.viewport.yOf(selection.startMillis, geometry.heightPx) - y)
    val toEnd = abs(geometry.viewport.yOf(selection.endMillis, geometry.heightPx) - y)
    return when {
        minOf(toStart, toEnd) > reachPx -> null
        toEnd <= toStart -> DragTarget.SelectionEnd
        else -> DragTarget.SelectionStart
    }
}

/** How much time [px] is at the viewport's scale. */
fun reachMillis(px: Float, viewport: TimelineViewport, heightPx: Float): Long = (px.toDouble() * viewport.spanMillis / heightPx).toLong()

/** The candidate (sorted) nearest to [timeMillis] when it is at most [toleranceMillis] away, else [timeMillis] itself. */
fun snapTime(timeMillis: Long, sortedCandidates: LongArray, toleranceMillis: Long): Long {
    val found = sortedCandidates.binarySearch(timeMillis)
    if (found >= 0) return timeMillis
    val after = -found - 1
    var best = timeMillis
    var distance = toleranceMillis + 1
    for (i in after - 1..after) {
        if (i !in sortedCandidates.indices) continue
        val away = abs(sortedCandidates[i] - timeMillis)
        if (away < distance) {
            distance = away
            best = sortedCandidates[i]
        }
    }
    return best
}

/** A drag in progress: [target] null selects a new range from [anchorMillis] to [timeMillis], else the target is at [timeMillis]. */
data class DragState(val target: DragTarget?, val anchorMillis: Long, val timeMillis: Long) {
    /** Where [label] starts while this drag is shown. */
    fun startOf(label: Label): Long = if (target?.movesStartOf(label) == true) timeMillis else label.startMillis

    fun endOf(label: Label): Long = if (target?.movesEndOf(label) == true) timeMillis else label.endMillis

    /** The selected span while this drag is shown, or null when it leaves the selection as it is. */
    fun selectionSpan(selection: Selection?): Pair<Long, Long>? {
        val (from, to) = when (target) {
            null -> anchorMillis to timeMillis
            DragTarget.SelectionStart -> timeMillis to (selection ?: return null).endMillis
            DragTarget.SelectionEnd -> (selection ?: return null).startMillis to timeMillis
            is DragTarget.LabelEdge, is DragTarget.Boundary -> return null
        }
        return minOf(from, to) to maxOf(from, to)
    }
}

/**
 * The sorted times a drag snaps to: [base] (locs and detected edges, sorted) merged with the edges of [labels] (in time order, not
 * overlapping, so their edges are sorted too), without the edge being dragged.
 */
fun snapCandidates(base: LongArray, labels: List<Label>, dragged: DragTarget?): LongArray {
    val edges = LongArray(labels.size * 2)
    var count = 0
    labels.forEach { label ->
        if (dragged?.movesStartOf(label) != true) edges[count++] = label.startMillis
        if (dragged?.movesEndOf(label) != true) edges[count++] = label.endMillis
    }
    return mergeSorted(base, edges, count)
}

/** The sorted [first] and the first [secondCount] of the sorted [second] in one sorted array. */
private fun mergeSorted(first: LongArray, second: LongArray, secondCount: Int): LongArray {
    val merged = LongArray(first.size + secondCount)
    var fromFirst = 0
    var fromSecond = 0
    for (i in merged.indices) {
        val takeFirst = fromSecond >= secondCount || (fromFirst < first.size && first[fromFirst] <= second[fromSecond])
        merged[i] = if (takeFirst) first[fromFirst++] else second[fromSecond++]
    }
    return merged
}
