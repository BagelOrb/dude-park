package com.bagelorb.dudepark.domain.classification

import java.time.Duration

/** How fast one class that moves usually goes: a normal distribution, and the share of the time it stands still all the same. */
data class ClassSpeed(val meanMetersPerSecond: Double, val spreadMetersPerSecond: Double, val standstillFraction: Double)

/**
 * The tunable numbers of the classification as the code uses them (metres, seconds, fractions, durations), taken from the settings
 * (`assets/settings/defaults.json`, groups `classification` and `detection`; `core.settings` builds this). There are no defaults here.
 * What each one does: docs/specs/activity-classification.md.
 */
data class ClassificationSettings(
    /** σ_0: the spread of the speeds reported while standing still. */
    val stillSpeedSpreadMetersPerSecond: Double,
    val onFoot: ClassSpeed,
    val bicycle: ClassSpeed,
    val vehicle: ClassSpeed,
    /** o: the share of speeds that are nonsense, spread evenly up to [maxSpeedMetersPerSecond]. */
    val outlierFraction: Double,
    val maxSpeedMetersPerSecond: Double,
    /** σ_v of a speed that comes without one. */
    val defaultSpeedAccuracyMetersPerSecond: Double,
    /** The accuracy of a position that comes without one. */
    val defaultAccuracyMeters: Double,
    val speedWeight: Double,
    val distanceWeight: Double,
    val estimateWeight: Double,
    /** f: what keeps the log of a confidence of zero finite. */
    val estimateFloor: Double,
    /** Evidence counts once per this much time. */
    val evidenceTime: Duration,
    val distanceWindow: Duration,
    /** D: how long a period typically lasts. */
    val typicalPeriod: Duration,
    /** How likely a direct change between Vehicle and Bicycle is, compared with another change. */
    val directRideChange: Double,
    val minPeriod: Duration,
    /** Detection's: a longer time between two points is untracked. */
    val maxGap: Duration,
    /** Detection's: an estimate holds at most this long. */
    val estimateMaxAge: Duration,
)
