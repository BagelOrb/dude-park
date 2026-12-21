package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Duration
import java.time.Instant
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** A fix joins a stationary period when it is within this many times its own accuracy (one standard deviation) of the period's mean position. */
const val STILL_GATE = 2.0

/** A fix joins a stationary period only when it is at most this long after the period's last fix. */
val MAX_GAP: Duration = Duration.ofMinutes(5)

/** Fixes with a worse accuracy (metres) never join a stationary period. */
const val MAX_JOIN_ACCURACY = 100f

/**
 * Merges periods of standing still into one [TrackPoint.Stationary] each (periods of one fix stay [TrackPoint.Single]).
 * Fixes are sorted by time first; the rules and the constants are in docs/specs/map-explore.md.
 */
fun mergeStationaryPeriods(fixes: List<LocationFix>): List<TrackPoint> {
    val result = mutableListOf<TrackPoint>()
    var period: Period? = null

    fun close() {
        period?.let { result += it.toTrackPoint() }
        period = null
    }

    for (fix in fixes.sortedBy { it.time }) {
        val accuracy = fix.accuracyMeters?.takeIf { it > 0f && it <= MAX_JOIN_ACCURACY }
        val current = period
        when {
            accuracy == null -> {
                close()
                result += TrackPoint.Single(fix)
            }
            current != null && current.accepts(fix, accuracy) -> current.add(fix, accuracy)
            else -> {
                close()
                period = Period(fix, accuracy)
            }
        }
    }
    close()
    return result
}

/** The fixes of one candidate period, with the running inverse-variance weighted mean position. */
private class Period(private val first: LocationFix, accuracy: Float) {
    private var lastTime: Instant = first.time
    private var count = 1
    private var smallestAccuracy = accuracy
    private var weightSum = weight(accuracy)
    private var latitudeSum = first.latitude * weightSum
    private var longitudeSum = first.longitude * weightSum

    private val meanLatitude get() = latitudeSum / weightSum
    private val meanLongitude get() = longitudeSum / weightSum

    fun accepts(fix: LocationFix, accuracy: Float): Boolean =
        Duration.between(lastTime, fix.time) <= MAX_GAP &&
            distanceMeters(meanLatitude, meanLongitude, fix.latitude, fix.longitude) <= STILL_GATE * accuracy

    fun add(fix: LocationFix, accuracy: Float) {
        val w = weight(accuracy)
        weightSum += w
        latitudeSum += fix.latitude * w
        longitudeSum += fix.longitude * w
        lastTime = fix.time
        count++
        smallestAccuracy = min(smallestAccuracy, accuracy)
    }

    fun toTrackPoint(): TrackPoint =
        if (count == 1) {
            TrackPoint.Single(first)
        } else {
            TrackPoint.Stationary(meanLatitude, meanLongitude, first.time, lastTime, count, smallestAccuracy)
        }

    private fun weight(accuracy: Float) = 1.0 / (accuracy.toDouble() * accuracy)
}

private fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = sin(dLat / 2) * sin(dLat / 2) +
        cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2) * sin(dLon / 2)
    return 2 * EARTH_RADIUS_METERS * asin(sqrt(a))
}

private const val EARTH_RADIUS_METERS = 6_371_008.8
