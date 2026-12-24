package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import java.time.Duration

private const val SECONDS_PER_MINUTE = 60.0
private const val KMH_PER_METER_PER_SECOND = 3.6

/**
 * Leaves out each single loc that phones now and then place far away while claiming to be sure of it: getting there and straight back
 * would both take more than [DetectionSettings.jumpSpeedKmh], whatever the errors of the locs, yet the locs around it are at most a
 * walk apart. A loc that reports movement stays, and so does one with more than [DetectionSettings.maxGap] between the locs around it:
 * that leaves time for a real trip. Two such locs in a row stay too, as nothing tells them from a ride; of a fast ride out and back at
 * most the turn is left out. [locs] are in time order.
 */
fun withoutJumps(locs: List<Loc>, settings: DetectionSettings): List<Loc> = locs.filterIndexed { i, loc ->
    i == 0 || i == locs.lastIndex || !isJump(locs[i - 1], loc, locs[i + 1], settings)
}

private fun isJump(before: Loc, loc: Loc, after: Loc, settings: DetectionSettings): Boolean {
    val walking = settings.walkingSpeedMetersPerMinute / SECONDS_PER_MINUTE
    val between = Duration.between(before.time, after.time)
    if (between > settings.maxGap || (loc.speedMetersPerSecond ?: 0f) > walking) return false
    if (metersBetween(before, after) > walking * secondsOf(between) + errorsOf(before, after)) return false
    return needsMoreThanJumpSpeed(before, loc, settings) && needsMoreThanJumpSpeed(loc, after, settings)
}

private fun needsMoreThanJumpSpeed(from: Loc, to: Loc, settings: DetectionSettings): Boolean {
    val reachable = settings.jumpSpeedKmh / KMH_PER_METER_PER_SECOND * secondsOf(Duration.between(from.time, to.time))
    return metersBetween(from, to) - errorsOf(from, to) > reachable
}

private fun errorsOf(a: Loc, b: Loc): Double = ((a.accuracyMeters ?: 0f) + (b.accuracyMeters ?: 0f)).toDouble()

private fun metersBetween(a: Loc, b: Loc): Double = distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude)

private fun secondsOf(duration: Duration): Double = duration.toMillis() / 1000.0
