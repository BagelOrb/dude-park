package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix

/** One part of the explanation of the track found by [segmentTrack] (docs/specs/track-segmentation.md). The segments come in time order. */
sealed interface TrackSegment {
    /** Standing still: two or more fixes around one position. Bridging (T12) turns it into a stationary point. */
    data class Stop(val fixes: List<LocationFix>) : TrackSegment

    /** Moving at a constant velocity (m/s, east and north): three or more fixes, drawn as single fixes. */
    data class Move(val fixes: List<LocationFix>, val eastMetersPerSecond: Double, val northMetersPerSecond: Double) : TrackSegment

    /** A single fix: one the segmentation left alone (no usable accuracy) or one that no neighbour explains better. */
    data class Lone(val fix: LocationFix) : TrackSegment
}
