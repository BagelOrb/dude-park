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

    /** A stationary period of two or more fixes: the weighted mean position (without outliers), [time] to [endTime], and the combined accuracy of its fixes (the 68 % radius of the period's σ, docs/specs/still-period-gaps.md). */
    data class Stationary(
        val latitude: Double,
        val longitude: Double,
        override val time: Instant,
        val endTime: Instant,
        val fixCount: Int,
        val accuracyMeters: Float,
        /** How many of the [fixCount] fixes are outliers bridged inside the period: counted, but not part of the position or accuracy. */
        val outlierCount: Int = 0,
    ) : TrackPoint
}
