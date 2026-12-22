package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix

/** One part of the explanation of the track found by [segmentTrack] (docs/specs/track-segmentation.md). */
sealed interface TrackSegment {
    /** The locs of the segment, in time order. */
    val fixes: List<LocationFix>

    /**
     * Standing still around one position: at least [DetectionSettings.minStopLocs] locs. Bridging (T12) turns it into a stationary
     * point.
     */
    data class Stop(override val fixes: List<LocationFix>) : TrackSegment

    /** Moving at a constant velocity (metres per minute, east and north): at least 3 locs, drawn as single locs. */
    data class Move(override val fixes: List<LocationFix>, val eastMetersPerMinute: Double, val northMetersPerMinute: Double) : TrackSegment

    /** A loc on its own: without usable accuracy, the second of two at one time, or in a block of fewer than 3 fitted locs. */
    data class Lone(val fix: LocationFix) : TrackSegment {
        override val fixes: List<LocationFix> get() = listOf(fix)
    }
}
