package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.selection.Selection
import kotlin.math.abs

/** The time ↔ x mapping of the scrubber bar, [insetPx] free at both sides so a handle at an end is whole. */
class ScrubberGeometry(val startMillis: Long, val endMillis: Long, val widthPx: Float, val insetPx: Float) {
    private val barPx = (widthPx - 2 * insetPx).coerceAtLeast(1f)

    fun x(timeMillis: Long): Float {
        if (endMillis <= startMillis) return insetPx
        return insetPx + barPx * ((timeMillis - startMillis).toDouble() / (endMillis - startMillis)).coerceIn(0.0, 1.0).toFloat()
    }

    fun time(x: Float): Long = startMillis + ((endMillis - startMillis) * ((x - insetPx) / barPx).coerceIn(0f, 1f).toDouble()).toLong()
}

/** The time the scrubber spans: from the first point's start to the last one's end; null without points. */
fun scrubberRange(points: List<MapPoint>): Pair<Long, Long>? =
    if (points.isEmpty()) null else points.first().startMillis to points.reachMillis()

enum class ScrubberDrag { PLAYHEAD, START_HANDLE, END_HANDLE }

/**
 * What a touch at ([x], [y]) on the scrubber drags: a selection handle (below the bar, within [touchPx]; the nearer one) or else the
 * playhead. With no selection the handles sit at the two ends.
 */
fun scrubberDrag(x: Float, y: Float, barY: Float, geometry: ScrubberGeometry, selection: Selection?, touchPx: Float): ScrubberDrag {
    if (y <= barY) return ScrubberDrag.PLAYHEAD
    val toStart = abs(x - geometry.x(selection?.startMillis ?: geometry.startMillis))
    val toEnd = abs(x - geometry.x(selection?.endMillis ?: geometry.endMillis))
    return when {
        minOf(toStart, toEnd) > touchPx -> ScrubberDrag.PLAYHEAD
        toStart <= toEnd -> ScrubberDrag.START_HANDLE
        else -> ScrubberDrag.END_HANDLE
    }
}

/** How fast playback runs: seconds of track per second. */
enum class PlaybackSpeed(val factor: Int) { REAL(1), MINUTE(60), TEN_MINUTES(600) }

/** The playhead after [elapsedMillis] of playing; `playing` becomes false at [endMillis]. */
data class PlaybackStep(val playheadMillis: Long, val playing: Boolean)

fun advancePlayback(playheadMillis: Long, elapsedMillis: Long, speed: PlaybackSpeed, endMillis: Long): PlaybackStep {
    val next = playheadMillis + elapsedMillis * speed.factor
    return if (next >= endMillis) PlaybackStep(endMillis, false) else PlaybackStep(next, true)
}

/** The first of the sorted [times] strictly after [timeMillis]. */
fun nextAfter(times: List<Long>, timeMillis: Long): Long? = times.firstOrNull { it > timeMillis }

/** The last of the sorted [times] strictly before [timeMillis]. */
fun previousBefore(times: List<Long>, timeMillis: Long): Long? = times.lastOrNull { it < timeMillis }
