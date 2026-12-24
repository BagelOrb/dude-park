package com.bagelorb.dudepark.domain.detection

import java.time.Duration

/**
 * The tunable numbers of the detection code, as the code uses them (a fraction, durations), taken from the settings
 * (`assets/settings/defaults.json`, group `detection`; `core.settings` builds this). There are no defaults here: the defaults
 * file is the only place they are written.
 */
data class DetectionSettings(
    /** Locs with a worse accuracy (metres) are hidden by [filterInaccurate]; null while nothing is hidden. */
    val accuracyLimitMeters: Float?,
    /** The significance level α of every statistical test of the stationary merge, as a fraction (0.05 is 5 %). */
    val significance: Double,
    /** A loc joins a stationary period only when it is at most this long after the period's last loc. */
    val maxGap: Duration,
    /** Locs with a worse accuracy (metres) never join a stationary period. */
    val maxJoinAccuracyMeters: Float,
    /** How much older than a loc an activity estimate may be and still belong to it. */
    val estimateMaxAge: Duration,
    /** The correlation time τ: locs this far apart count as independent samples (n_eff in docs/specs/still-period-gaps.md). */
    val errorCorrelation: Duration,
    /** Two stops are bridged only when the second starts at most this long after the first ends. */
    val maxBridgeGap: Duration,
    /** An activity estimate with a moving type at least this confident (percent, 0–100) blocks bridging. */
    val movingConfidence: Int,
    /** V: normal walking, the scale of a Move's velocity in the segmentation. */
    val walkingSpeedMetersPerMinute: Int,
    /** A segment's position prior reaches this many minutes of walking (σ_p = V × reach). */
    val positionReachMinutes: Int,
    /** The fewest locs of a Stop of the segmentation. */
    val minStopLocs: Int,
    /** One loc that would take more than this speed to reach and to come back from is ignored: see [withoutJumps]. */
    val jumpSpeedKmh: Int,
)
