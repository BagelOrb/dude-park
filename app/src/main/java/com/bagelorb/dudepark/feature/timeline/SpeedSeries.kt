package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration

data class SpeedPoint(val timeMillis: Long, val metersPerSecond: Float)

/**
 * The speed at each loc (the locs in time order): the GPS speed, else the distance from the previous loc over the time between.
 * A loc with neither (the first, or after more than [maxGap]) has none.
 */
fun speedSeries(fixes: List<LocationFix>, maxGap: Duration): List<SpeedPoint> {
    val series = ArrayList<SpeedPoint>(fixes.size)
    var previous: LocationFix? = null
    for (fix in fixes) {
        val speed = fix.speedMetersPerSecond ?: previous?.let { derivedSpeed(it, fix, maxGap) }
        if (speed != null) series += SpeedPoint(fix.time.toEpochMilli(), speed)
        previous = fix
    }
    return series
}

private fun derivedSpeed(from: LocationFix, to: LocationFix, maxGap: Duration): Float? {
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

/**
 * From [fromIndex] until the first point after [toMillis], the fastest point of each [bucketMillis] (a pixel of the screen), so a
 * dense log draws no more points than the screen has rows. [draw] gets the point and whether a line joins it to the one before: not
 * across more than [maxGapMillis], which also splits a bucket.
 */
inline fun List<SpeedPoint>.forEachThinned(
    fromIndex: Int,
    toMillis: Long,
    bucketMillis: Long,
    maxGapMillis: Long,
    draw: (timeMillis: Long, metersPerSecond: Float, joined: Boolean) -> Unit,
) {
    var index = fromIndex
    var best: SpeedPoint? = null
    var bucket = 0L
    var joined = false
    while (index < size) {
        val point = this[index]
        val afterGap = index > fromIndex && point.timeMillis - this[index - 1].timeMillis > maxGapMillis
        val pointBucket = Math.floorDiv(point.timeMillis, bucketMillis)
        val held = best
        if (held != null && (pointBucket != bucket || afterGap)) {
            draw(held.timeMillis, held.metersPerSecond, joined)
            best = null
        }
        val current = best
        if (current == null) {
            best = point
            bucket = pointBucket
            joined = index > fromIndex && !afterGap
        } else if (point.metersPerSecond > current.metersPerSecond) {
            best = point
        }
        index++
        if (point.timeMillis > toMillis) break
    }
    best?.let { draw(it.timeMillis, it.metersPerSecond, joined) }
}
