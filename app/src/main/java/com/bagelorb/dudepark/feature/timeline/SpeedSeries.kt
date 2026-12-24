package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration

data class SpeedPoint(val timeMillis: Long, val metersPerSecond: Float)

/**
 * The speed at each loc (the locs in time order): the GPS speed, else the distance from the previous loc over the time between.
 * A loc with neither (the first, or after more than [maxGap]) has none.
 */
fun speedSeries(locs: List<Loc>, maxGap: Duration): List<SpeedPoint> {
    val series = ArrayList<SpeedPoint>(locs.size)
    var previous: Loc? = null
    for (loc in locs) {
        val speed = loc.speedMetersPerSecond ?: previous?.let { derivedSpeed(it, loc, maxGap) }
        if (speed != null) series += SpeedPoint(loc.time.toEpochMilli(), speed)
        previous = loc
    }
    return series
}

private fun derivedSpeed(from: Loc, to: Loc, maxGap: Duration): Float? {
    val between = Duration.between(from.time, to.time)
    if (between <= Duration.ZERO || between > maxGap) return null
    return (distanceMeters(from.latitude, from.longitude, to.latitude, to.longitude) / (between.toMillis() / 1000.0)).toFloat()
}

/** The index of the first point at or after [timeMillis]; the points are in time order. */
fun List<SpeedPoint>.firstIndexFrom(timeMillis: Long): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].timeMillis >= timeMillis) high = mid else low = mid + 1
    }
    return low
}
