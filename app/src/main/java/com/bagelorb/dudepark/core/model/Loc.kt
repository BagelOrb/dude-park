package com.bagelorb.dudepark.core.model

import java.time.Instant

/** One position reported by a location provider. Optional values are null when the provider didn't report them. */
data class Loc(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val altitudeMeters: Double?,
    val speedMetersPerSecond: Float?,
    val bearingDegrees: Float?,
    /** When the position was determined (UTC). */
    val time: Instant,
    /** Provider name, e.g. "gps". */
    val provider: String,
    /** Optional facts about the loc, or null when there are none. */
    val extra: LocExtra?,
)
