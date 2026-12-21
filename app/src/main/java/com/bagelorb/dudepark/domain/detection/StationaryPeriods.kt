package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Duration
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A fix joins a stationary period only when it is at most this long after the period's last fix. */
val MAX_GAP: Duration = Duration.ofMinutes(5)

/** Fixes with a worse accuracy (metres) never join a stationary period. */
const val MAX_JOIN_ACCURACY = 100f

/**
 * Merges periods of standing still into one [TrackPoint.Stationary] each (periods of one fix stay [TrackPoint.Single]).
 * Fixes are sorted by time first. A fix joins a period when it is not significantly (level [significance]) away from the period's
 * mean; afterwards a single outlier between two periods at one spot is bridged when it is plausible noise for a period that long.
 * The rules and the statistics are in docs/specs/stationary-statistics.md.
 */
fun mergeStationaryPeriods(fixes: List<LocationFix>, significance: Double = DEFAULT_SIGNIFICANCE): List<TrackPoint> {
    val critical = chiSquare2Critical(significance)
    val segments = mutableListOf<Segment>()
    var period: Period? = null

    fun close() {
        period?.let { segments += Segment.Run(it) }
        period = null
    }

    for (fix in fixes.sortedBy { it.time }) {
        val accuracy = fix.accuracyMeters?.takeIf { it > 0f && it <= MAX_JOIN_ACCURACY }
        val current = period
        when {
            accuracy == null -> {
                close()
                segments += Segment.Alone(fix)
            }
            current != null && current.accepts(fix, accuracy, critical) -> current.add(fix, accuracy)
            else -> {
                close()
                period = Period(fix, accuracy)
            }
        }
    }
    close()
    return bridgeOutliers(segments, significance, critical).map { it.toTrackPoint() }
}

/** What the join step leaves: a [Run] of fixes with usable accuracy (one or more), or a fix that [Alone] has none. */
private sealed interface Segment {
    class Run(val period: Period) : Segment

    class Alone(val fix: LocationFix) : Segment

    fun toTrackPoint(): TrackPoint = when (this) {
        is Run -> period.toTrackPoint()
        is Alone -> TrackPoint.Single(fix)
    }
}

/** One greedy walk, left to right: period A (2+ fixes), one fix o, period B; the merged period can bridge again with the next. */
private fun bridgeOutliers(segments: List<Segment>, significance: Double, critical: Double): List<Segment> {
    val result = mutableListOf<Segment>()
    for (segment in segments) {
        val b = (segment as? Segment.Run)?.period
        val o = (result.getOrNull(result.size - 1) as? Segment.Run)?.period
        val a = (result.getOrNull(result.size - 2) as? Segment.Run)?.period
        if (a != null && b != null && o != null && a.canBridge(o, b, significance, critical)) {
            result.removeAt(result.size - 1)
            result.removeAt(result.size - 1)
            result += Segment.Run(a.bridged(o, b))
        } else {
            result += segment
        }
    }
    return result
}

/** The fixes of one candidate period, with the running inverse-variance weighted mean position. Outliers count as fixes but not toward the mean. */
private class Period private constructor(
    private val first: LocationFix,
    private var lastTime: Instant,
    private var count: Int,
    private var outliers: Int,
    private var smallestAccuracy: Float,
    private var weightSum: Double,
    private var latitudeSum: Double,
    private var longitudeSum: Double,
) {
    constructor(first: LocationFix, accuracy: Float) :
        this(first, first.time, 1, 0, accuracy, weight(accuracy), first.latitude * weight(accuracy), first.longitude * weight(accuracy))

    private val meanLatitude get() = latitudeSum / weightSum
    private val meanLongitude get() = longitudeSum / weightSum

    /** The period's error is its smallest sigma: successive fixes share most of their error, so averaging doesn't shrink it by sqrt(n). */
    private val sigma get() = sigmaFromAccuracy(smallestAccuracy.toDouble())

    private val firstTime get() = first.time

    fun accepts(fix: LocationFix, accuracy: Float, critical: Double): Boolean {
        val fixSigma = sigmaFromAccuracy(accuracy.toDouble())
        val distance = distanceMeters(meanLatitude, meanLongitude, fix.latitude, fix.longitude)
        return Duration.between(lastTime, fix.time) <= MAX_GAP && distance * distance <= critical * (fixSigma * fixSigma + sigma * sigma)
    }

    fun add(fix: LocationFix, accuracy: Float) {
        val w = weight(accuracy)
        weightSum += w
        latitudeSum += fix.latitude * w
        longitudeSum += fix.longitude * w
        lastTime = fix.time
        count++
        smallestAccuracy = min(smallestAccuracy, accuracy)
    }

    /** Whether this period (A), the single-fix [outlier] and [after] (B) form one period: close in time, one spot, and a plausible outlier. */
    fun canBridge(outlier: Period, after: Period, significance: Double, critical: Double): Boolean {
        if (count < 2 || outlier.count != 1) return false
        if (Duration.between(lastTime, outlier.firstTime) > MAX_GAP || Duration.between(outlier.lastTime, after.firstTime) > MAX_GAP) return false
        val spotDistance = distanceMeters(meanLatitude, meanLongitude, after.meanLatitude, after.meanLongitude)
        if (spotDistance * spotDistance > critical * (sigma * sigma + after.sigma * after.sigma)) return false

        val without = combined(after)
        val distance = distanceMeters(without.meanLatitude, without.meanLongitude, outlier.first.latitude, outlier.first.longitude)
        val outlierSigma = outlier.sigma
        val zSquared = distance * distance / (outlierSigma * outlierSigma + without.sigma * without.sigma)
        // Sidak: the chance that at least one of N fixes strays this far by noise alone.
        val n = count + after.count + 1
        val anyStray = -expm1(n * ln1p(-exp(-zSquared / 2)))
        return anyStray >= significance
    }

    fun bridged(outlier: Period, after: Period): Period =
        combined(after).also {
            it.count += 1
            it.outliers += 1
            it.lastTime = after.lastTime
        }

    /** A copy with this period's and [other]'s fixes together (their outliers included in the counts). */
    private fun combined(other: Period) = Period(
        first, other.lastTime, count + other.count, outliers + other.outliers, min(smallestAccuracy, other.smallestAccuracy),
        weightSum + other.weightSum, latitudeSum + other.latitudeSum, longitudeSum + other.longitudeSum,
    )

    fun toTrackPoint(): TrackPoint =
        if (count == 1) {
            TrackPoint.Single(first)
        } else {
            TrackPoint.Stationary(meanLatitude, meanLongitude, first.time, lastTime, count, smallestAccuracy, outliers)
        }

    private companion object {
        fun weight(accuracy: Float) = 1.0 / (accuracy.toDouble() * accuracy)
    }
}

private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
}

private const val EARTH_RADIUS_METERS = 6_371_008.8
