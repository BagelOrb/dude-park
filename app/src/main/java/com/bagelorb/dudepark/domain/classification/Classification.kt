package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.domain.detection.TrackPoint

/** A time `[startMillis, endMillis)` in which the user did one thing. */
data class ActivityPeriod(val startMillis: Long, val endMillis: Long, val activityClass: ActivityClass)

/**
 * What each kind of evidence says about one point of the track by itself, unweighted, for the loc inspector; null for a kind that says
 * nothing. [speed] is the loc's own, [way] that of the way to and from it (and, for a stop, of standing there), [estimate] that of the
 * Google estimate matched to it.
 */
data class PointEvidence(val speed: ClassScores?, val way: ClassScores?, val estimate: ClassScores?)

/**
 * The classes of a track: of each point, of each piece between two successive points (null: untracked), and the [periods] in time
 * order, which don't overlap and have some length. A point and the pieces beside it that are in its period have one class.
 */
class Classification internal constructor(
    val pointClasses: List<ActivityClass>,
    val pieceClasses: List<ActivityClass?>,
    val periods: List<ActivityPeriod>,
    private val units: Units,
    private val evidence: Evidence,
) {
    /** The evidence about point [index] of the track. */
    fun evidenceOf(index: Int): PointEvidence {
        val pieces = listOf(index - 1, index).filter(units::isTrackedPiece).map { 2 * it + 1 }
        val stop = listOfNotNull((2 * index).takeIf { units.points[index] is TrackPoint.Stationary })
        return PointEvidence(
            speed = evidence.speedLikelihoods(index)?.let(::ClassScores),
            way = added((pieces + stop).mapNotNull(evidence::wayLikelihoods)),
            estimate = evidence.estimateLikelihoods(index)?.let(::ClassScores),
        )
    }

    private fun added(scores: List<DoubleArray>): ClassScores? =
        if (scores.isEmpty()) null else ClassScores(DoubleArray(CLASSES.size).also { sum -> scores.forEach(sum::add) })
}
