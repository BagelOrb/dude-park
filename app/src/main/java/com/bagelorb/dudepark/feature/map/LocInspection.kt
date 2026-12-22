package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.model.estimateFor
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant

/** Everything stored about one loc, its matched activity estimate, and how far the neighbouring locs are. */
data class LocInspection(
    val loc: LocationFix,
    val estimate: ActivityEstimate?,
    val estimateAge: Duration?,
    val previousMeters: Double?,
    val sincePrevious: Duration?,
    val nextMeters: Double?,
    val untilNext: Duration?,
)

/** The loc at [time] in [locs] (oldest first), or null if there is none. */
fun inspectLoc(locs: List<LocationFix>, time: Instant, estimates: List<ActivityEstimate>, maxAge: Duration): LocInspection? {
    val index = locs.indexOfFirst { it.time == time }
    if (index < 0) return null
    val loc = locs[index]
    val estimate = estimateFor(loc.time, estimates, maxAge)
    val previous = locs.getOrNull(index - 1)
    val next = locs.getOrNull(index + 1)
    fun metres(other: LocationFix) = distanceMeters(loc.latitude, loc.longitude, other.latitude, other.longitude)
    return LocInspection(
        loc, estimate, estimate?.let { Duration.between(it.time, loc.time) },
        previous?.let(::metres), previous?.let { Duration.between(it.time, loc.time) },
        next?.let(::metres), next?.let { Duration.between(loc.time, it.time) },
    )
}
