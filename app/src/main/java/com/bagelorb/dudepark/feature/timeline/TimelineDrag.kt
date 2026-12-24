package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.selection.Selection
import kotlin.math.abs

/** What a drag starting on the Timeline takes hold of: an end of the selection. */
enum class DragTarget { SelectionStart, SelectionEnd }

/**
 * The end of [selection] that a drag from ([x], [y]) takes hold of, the nearer one within [reachPx] along the time axis; null to leave
 * the drag to scrolling.
 */
fun dragTargetAt(x: Float, y: Float, geometry: TimelineGeometry, selection: Selection?, reachPx: Float): DragTarget? {
    if (selection == null || x < geometry.layout.gutterPx) return null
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
    /** The selected span while this drag is shown, or null when it has no selection to move an end of. */
    fun selectionSpan(selection: Selection?): Pair<Long, Long>? {
        val (from, to) = when (target) {
            null -> anchorMillis to timeMillis
            DragTarget.SelectionStart -> timeMillis to (selection ?: return null).endMillis
            DragTarget.SelectionEnd -> (selection ?: return null).startMillis to timeMillis
        }
        return minOf(from, to) to maxOf(from, to)
    }
}
