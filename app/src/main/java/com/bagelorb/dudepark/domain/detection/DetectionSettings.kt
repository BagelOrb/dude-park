package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import java.time.Duration
import kotlin.math.roundToLong

/**
 * The tunable numbers of the detection code, as the code uses them (a fraction, durations), taken from the settings
 * (`assets/settings/defaults.json`, group `detection`). There are no defaults here: the defaults file is the only place they are written.
 */
data class DetectionSettings(
    /** Fixes with a worse accuracy (metres) are hidden by [filterInaccurate]. */
    val accuracyLimitMeters: Float,
    /** The significance level α of every statistical test of the stationary merge, as a fraction (0.05 is 5 %). */
    val significance: Double,
    /** A fix joins a stationary period only when it is at most this long after the period's last fix. */
    val maxGap: Duration,
    /** Fixes with a worse accuracy (metres) never join a stationary period. */
    val maxJoinAccuracyMeters: Float,
    /** How much older than a fix an activity estimate may be and still belong to it. */
    val estimateMaxAge: Duration,
    /** The correlation time τ: fixes this far apart count as independent samples (n_eff in docs/specs/still-period-gaps.md). */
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
) {
    companion object {
        fun from(settings: Settings) = DetectionSettings(
            accuracyLimitMeters = settings.int(SettingKeys.ACCURACY_LIMIT_METERS).toFloat(),
            significance = significanceFraction(settings.double(SettingKeys.SIGNIFICANCE_PERCENT)),
            maxGap = Duration.ofMinutes(settings.int(SettingKeys.MAX_GAP_MINUTES).toLong()),
            maxJoinAccuracyMeters = settings.int(SettingKeys.MAX_JOIN_ACCURACY_METERS).toFloat(),
            estimateMaxAge = Duration.ofMinutes(settings.int(SettingKeys.ESTIMATE_MAX_AGE_MINUTES).toLong()),
            errorCorrelation = Duration.ofMillis((settings.double(SettingKeys.ERROR_CORRELATION_MINUTES) * MILLIS_PER_MINUTE).roundToLong()),
            maxBridgeGap = Duration.ofMinutes(settings.int(SettingKeys.MAX_BRIDGE_GAP_MINUTES).toLong()),
            movingConfidence = settings.int(SettingKeys.MOVING_CONFIDENCE_PERCENT),
            walkingSpeedMetersPerMinute = settings.int(SettingKeys.WALKING_SPEED_METERS_PER_MINUTE),
            positionReachMinutes = settings.int(SettingKeys.POSITION_REACH_MINUTES),
            minStopLocs = settings.int(SettingKeys.MIN_STOP_LOCS),
        )

        private const val MILLIS_PER_MINUTE = 60_000
    }
}

/** The settings store the significance as a percent (5.0); this is the only place that turns it into a fraction (0.05). */
fun significanceFraction(percent: Double): Double = percent / 100
