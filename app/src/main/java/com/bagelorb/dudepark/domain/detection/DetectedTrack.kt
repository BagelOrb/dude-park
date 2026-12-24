package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import java.time.Duration
import java.time.Instant

/** The latest estimate at or before [time], at most [maxAge] earlier, by binary search. The list must be sorted by time. */
fun List<ActivityEstimate>.matchedAt(time: Instant, maxAge: Duration): ActivityEstimate? =
    getOrNull(firstIndexAfter(time) - 1)?.takeIf { it.time >= time.minus(maxAge) }

/**
 * One piece of track between two successive points: the Move it lies in, if any, and its class. The class is null exactly for an
 * untracked piece: one across a longer time without a loc than detection bridges, which is drawn and counted nowhere.
 */
data class TrackPiece(val move: TrackMove?, val activityClass: ActivityClass?)

/** The piece after each of [points] (in time order) but the last, with its class from [classes] and the Move whose span it lies in. */
fun trackPieces(points: List<TrackPoint>, classes: List<ActivityClass?>): List<TrackPiece> {
    // The points are in time order, so the Moves are met in the order of their starts.
    val moves = points.mapNotNull { (it as? TrackPoint.Single)?.move }.distinct()
    var next = 0 // the first Move that has not started by the piece's start
    return classes.mapIndexed { i, activityClass ->
        while (next < moves.size && moves[next].startTime <= points[i].time) next++
        val move = moves.getOrNull(next - 1)?.takeIf { points[i + 1].time <= it.endTime }
        TrackPiece(move, activityClass)
    }
}

private fun List<ActivityEstimate>.firstIndexAfter(time: Instant): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].time <= time) low = mid + 1 else high = mid
    }
    return low
}
