package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import java.time.Instant

/** One point of the track: either a single recorded fix, or a stationary period merged into one point. */
sealed interface TrackPoint {
    /** When the point starts: a fix's time, or the first fix of a stationary period. */
    val time: Instant

    /** When the point ends: a stop's end, a loc's own time. */
    val endTime: Instant

    /** A fix that is not part of a stop: a loc of a [move], or a Lone loc. */
    data class Single(val fix: LocationFix, val move: TrackMove? = null) : TrackPoint {
        override val time: Instant get() = fix.time
        override val endTime: Instant get() = fix.time
    }

    /**
     * A stationary period of at least [DetectionSettings.minStopLocs] locs: the weighted mean position (without outliers), [time] to
     * [endTime], and the combined accuracy of its locs (the 68 % radius of the period's σ, docs/specs/still-period-gaps.md).
     */
    data class Stationary(
        val latitude: Double,
        val longitude: Double,
        override val time: Instant,
        override val endTime: Instant,
        val fixCount: Int,
        val accuracyMeters: Float,
        /** How many of the [fixCount] fixes are outliers bridged inside the period: counted, but not part of the position or accuracy. */
        val outlierCount: Int = 0,
    ) : TrackPoint
}

/** The Move segment a single loc belongs to: its time span and the velocity the segmentation fitted (metres per minute). */
data class TrackMove(val startTime: Instant, val endTime: Instant, val eastMetersPerMinute: Double, val northMetersPerMinute: Double)
