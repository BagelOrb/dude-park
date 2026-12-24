package com.bagelorb.dudepark.domain.classification

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.distanceMeters
import com.bagelorb.dudepark.domain.detection.matchedAt
import com.bagelorb.dudepark.domain.detection.sigmaFromAccuracy
import java.time.Duration
import java.time.Instant
import kotlin.math.sqrt

private const val MILLIS_PER_SECOND = 1000.0

/**
 * The evidence about each unit of a track, per kind: the speed of a loc, the distance covered (or standing at a stop) and Google's
 * [estimates], sorted by time. For the chain each is weighted by its setting and the evidence time, and null when there is none or it
 * counts for nothing; the `…Likelihoods` functions give what a kind says by itself, unweighted.
 */
internal class Evidence(
    private val units: Units,
    private val estimates: List<ActivityEstimate>,
    private val settings: ClassificationSettings,
) {
    private val points = units.points
    private val windows = DistanceWindows(units, settings)
    private val evidenceMillis = settings.evidenceTime.toMillis().toDouble()

    /** All evidence of [unit] added up; an untracked piece has none. */
    fun add(unit: Int, into: DoubleArray) {
        if (!units.isTracked(unit)) return
        into.add(speed(unit))
        into.add(way(unit))
        into.add(estimate(unit))
    }

    /** The speed the loc of a dot reported, weighted. */
    fun speed(unit: Int): DoubleArray? {
        if (unit % 2 != 0 || points[unit / 2] !is TrackPoint.Single) return null
        return weighted(settings.speedWeight * dotTime(unit / 2)) { speedLikelihoods(unit / 2) }
    }

    /** The likelihoods of the speed that point [i] reported, if it is a loc with one. */
    fun speedLikelihoods(i: Int): DoubleArray? {
        val loc = (points[i] as? TrackPoint.Single)?.loc ?: return null
        val speed = loc.speedMetersPerSecond?.toDouble()?.takeIf { it >= 0 && it.isFinite() } ?: return null
        val accuracy = loc.extra?.speedAccuracyMetersPerSecond?.toDouble()
        val sigma = accuracy?.takeIf { it > 0 } ?: settings.defaultSpeedAccuracyMetersPerSecond
        return logSpeedLikelihoods(speed, sigma, settings)
    }

    /**
     * The distance over the window of a piece, or the standing still of a stop, weighted. A distance is one measurement: the pieces in its
     * window share it, however many they are.
     */
    fun way(unit: Int): DoubleArray? =
        weighted(settings.distanceWeight * units.duration(unit) / maxOf(evidenceMillis, windowMillis(unit))) { wayLikelihoods(unit) }

    /** How long the distance window of a piece is; a stop has none. */
    private fun windowMillis(unit: Int): Double {
        if (unit % 2 == 0) return 0.0
        val from = points[windows.first[unit / 2]].endTime
        return Duration.between(from, points[windows.last[unit / 2]].time).toMillis().toDouble()
    }

    /** The likelihoods of the speed over the window of a piece, or of standing still for a stop; null for a dot. */
    fun wayLikelihoods(unit: Int): DoubleArray? {
        if (unit % 2 == 0) {
            if (points[unit / 2] !is TrackPoint.Stationary) return null
            return logSpeedLikelihoods(0.0, 0.0, settings)
        }
        val from = positionOf(points[windows.first[unit / 2]], leaving = true)
        val to = positionOf(points[windows.last[unit / 2]], leaving = false)
        val seconds = (to.millis - from.millis) / MILLIS_PER_SECOND
        if (seconds <= 0) return null
        val meters = distanceMeters(from.latitude, from.longitude, to.latitude, to.longitude)
        val sigma = sqrt(from.sigma * from.sigma + to.sigma * to.sigma)
        return logSpeedLikelihoods(meters / seconds, sigma / seconds, settings)
    }

    /**
     * What the estimates say over the time of a stop or piece, each for as long as it holds in it. A dot has no duration: only when no
     * tracked piece is beside it, the estimate matched to its loc counts.
     */
    fun estimate(unit: Int): DoubleArray? {
        if (unit % 2 == 0 && points[unit / 2] is TrackPoint.Single) {
            return if (units.hasTrackedPiece(unit / 2)) null else matchedEstimate(unit / 2)
        }
        val from = units.start[unit]
        val to = units.end[unit]
        var sum: DoubleArray? = null
        var index = firstHoldingAfter(from)
        while (index < estimates.size && millisOf(index) < to) {
            val overlap = minOf(holdsUntil(index), to) - maxOf(millisOf(index), from)
            val scores = weighted(settings.estimateWeight * overlap / evidenceMillis) {
                logEstimateLikelihoods(estimates[index], settings.estimateFloor)
            }
            if (scores != null) sum = (sum ?: DoubleArray(CLASSES.size)).also { it.add(scores) }
            index++
        }
        return sum
    }

    /** The estimate matched to the loc of point [i], with the weight of that loc. */
    private fun matchedEstimate(i: Int): DoubleArray? = weighted(settings.estimateWeight * dotTime(i)) { estimateLikelihoods(i) }

    /** The likelihoods of the estimate matched to point [i], if there is one that says something. */
    fun estimateLikelihoods(i: Int): DoubleArray? {
        val time: Instant = points[i].time
        val estimate = estimates.matchedAt(time, settings.estimateMaxAge) ?: return null
        return logEstimateLikelihoods(estimate, settings.estimateFloor)
    }

    /** w of a dot: half of each tracked piece beside it, at most the evidence time, and 1 for a dot with no tracked piece. */
    private fun dotTime(i: Int): Double {
        if (!units.hasTrackedPiece(i)) return 1.0
        val before = if (units.isTrackedPiece(i - 1)) units.duration(2 * i - 1) else 0L
        val after = if (units.isTrackedPiece(i)) units.duration(2 * i + 1) else 0L
        return minOf(1.0, (before + after) / 2 / evidenceMillis)
    }

    /** Where a piece or window starts ([leaving] the point) or ends (reaching it): a stop's position at the edge of its time. */
    private fun positionOf(point: TrackPoint, leaving: Boolean): Position {
        val millis = (if (leaving) point.endTime else point.time).toEpochMilli()
        return when (point) {
            is TrackPoint.Stationary -> Position(point.latitude, point.longitude, sigmaOf(point.accuracyMeters), millis)
            is TrackPoint.Single -> Position(point.loc.latitude, point.loc.longitude, sigmaOf(point.loc.accuracyMeters), millis)
        }
    }

    private fun sigmaOf(accuracyMeters: Float?): Double =
        sigmaFromAccuracy(accuracyMeters?.takeIf { it > 0 }?.toDouble() ?: settings.defaultAccuracyMeters)

    private fun millisOf(index: Int): Long = estimates[index].time.toEpochMilli()

    /** An estimate holds until the next one, but at most the estimate age. Never earlier than the one before it. */
    private fun holdsUntil(index: Int): Long {
        val aged = millisOf(index) + settings.estimateMaxAge.toMillis()
        return if (index + 1 < estimates.size) minOf(aged, millisOf(index + 1)) else aged
    }

    private fun firstHoldingAfter(time: Long): Int {
        var low = 0
        var high = estimates.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (holdsUntil(middle) <= time) low = middle + 1 else high = middle
        }
        return low
    }
}

private class Position(val latitude: Double, val longitude: Double, val sigma: Double, val millis: Long)

/** [logs] times [weight]; null without logs or without weight (a weight of 0 also keeps 0 × -∞ out of the sums). */
private inline fun weighted(weight: Double, logs: () -> DoubleArray?): DoubleArray? {
    if (weight <= 0) return null
    val values = logs() ?: return null
    for (i in values.indices) values[i] *= weight
    return values
}

internal fun DoubleArray.add(other: DoubleArray?) {
    if (other == null) return
    for (i in indices) this[i] += other[i]
}
