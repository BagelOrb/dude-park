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
            if (atStart) minOf(timeMillis, label.endMillis - LabelEdits.MIN_LENGTH_MILLIS) else maxOf(timeMillis, label.startMillis + LabelEdits.MIN_LENGTH_MILLIS)
        is Boundary -> timeMillis.coerceIn(before.startMillis + LabelEdits.MIN_LENGTH_MILLIS, after.endMillis - LabelEdits.MIN_LENGTH_MILLIS)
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
    layout: TimelineLayout,
    viewport: TimelineViewport,
    heightPx: Float,
    selection: Selection?,
    labels: List<Label>,
    reachPx: Float,
    readOnly: Boolean = false,
): DragTarget? {
    if (selection == null || x < layout.gutterPx) return null
    if (!readOnly && x in layout.labels) {
        LabelEdits.selectedLabel(labels, selection.startMillis)?.let { label ->
            val toEnd = abs(viewport.yOf(label.endMillis, heightPx) - y)
            val toStart = abs(viewport.yOf(label.startMillis, heightPx) - y)
            if (minOf(toEnd, toStart) <= reachPx) {
                return if (toEnd <= toStart) {
                    labels.firstOrNull { it.startMillis == label.endMillis }?.let { DragTarget.Boundary(label, it) }
                        ?: DragTarget.LabelEdge(label, atStart = false)
                } else {
                    labels.firstOrNull { it.endMillis == label.startMillis }?.let { DragTarget.Boundary(it, label) }
                        ?: DragTarget.LabelEdge(label, atStart = true)
                }
            }
        }
    }
    val toStart = abs(viewport.yOf(selection.startMillis, heightPx) - y)
    val toEnd = abs(viewport.yOf(selection.endMillis, heightPx) - y)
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
    fun startOf(label: Label): Long = when {
        target is DragTarget.LabelEdge && target.atStart && target.label.id == label.id -> timeMillis
        target is DragTarget.Boundary && target.after.id == label.id -> timeMillis
        else -> label.startMillis
    }

    fun endOf(label: Label): Long = when {
        target is DragTarget.LabelEdge && !target.atStart && target.label.id == label.id -> timeMillis
        target is DragTarget.Boundary && target.before.id == label.id -> timeMillis
        else -> label.endMillis
    }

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
        val startDragged = (dragged is DragTarget.LabelEdge && dragged.atStart && dragged.label.id == label.id) ||
            (dragged is DragTarget.Boundary && dragged.after.id == label.id)
        val endDragged = (dragged is DragTarget.LabelEdge && !dragged.atStart && dragged.label.id == label.id) ||
            (dragged is DragTarget.Boundary && dragged.before.id == label.id)
        if (!startDragged) edges[count++] = label.startMillis
        if (!endDragged) edges[count++] = label.endMillis
    }
    val merged = LongArray(base.size + count)
    var fromBase = 0
    var fromEdges = 0
    for (i in merged.indices) {
        merged[i] = if (fromEdges >= count || (fromBase < base.size && base[fromBase] <= edges[fromEdges])) base[fromBase++] else edges[fromEdges++]
    }
    return merged
}
