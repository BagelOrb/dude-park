package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import java.time.Instant

/** One point of the track: either a single recorded loc, or a stationary period merged into one point. */
sealed interface TrackPoint {
    /** When the point starts: a loc's time, or the first loc of a stationary period. */
    val time: Instant

    /** When the point ends: a stop's end, a loc's own time. */
    val endTime: Instant

    /** A loc that is not part of a stop: a loc of a [move], or a Lone loc. */
    data class Single(val loc: Loc, val move: TrackMove? = null) : TrackPoint {
        override val time: Instant get() = loc.time
        override val endTime: Instant get() = loc.time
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
        val locCount: Int,
        val accuracyMeters: Float,
        /** How many of the [locCount] locs are outliers bridged inside the period: counted, but not part of the position or accuracy. */
        val outlierCount: Int = 0,
    ) : TrackPoint
}

/** The Move segment a single loc belongs to: its time span and the velocity the segmentation fitted (metres per minute). */
data class TrackMove(val startTime: Instant, val endTime: Instant, val eastMetersPerMinute: Double, val northMetersPerMinute: Double)
