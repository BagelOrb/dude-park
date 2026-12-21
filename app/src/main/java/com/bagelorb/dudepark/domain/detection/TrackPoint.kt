package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Instant

/** One point of the track: either a single recorded fix, or a stationary period merged into one point. */
sealed interface TrackPoint {
    /** When the point starts: a fix's time, or the first fix of a stationary period. */
    val time: Instant

    /** A fix that stands alone. */
    data class Single(val fix: LocationFix) : TrackPoint {
        override val time: Instant get() = fix.time
    }

    /** A stationary period of two or more fixes: the weighted mean position, [time] to [endTime], and the smallest accuracy among its fixes. */
    data class Stationary(
        val latitude: Double,
        val longitude: Double,
        override val time: Instant,
        val endTime: Instant,
        val fixCount: Int,
        val accuracyMeters: Float,
    ) : TrackPoint
}
