package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.domain.detection.DetectionSettings
import java.time.Duration
import kotlin.math.roundToLong

private const val MILLIS_PER_MINUTE = 60_000

/** What the detection code takes from the [settings]. */
fun detectionSettingsOf(settings: Settings) = DetectionSettings(
    accuracyLimitMeters = settings[SettingKeys.ACCURACY_LIMIT_METERS].toFloat()
        .takeIf { settings[SettingKeys.MAP_HIDE_INACCURATE] },
    significance = significanceFraction(settings[SettingKeys.SIGNIFICANCE_PERCENT]),
    maxGap = Duration.ofMinutes(settings[SettingKeys.MAX_GAP_MINUTES].toLong()),
    maxJoinAccuracyMeters = settings[SettingKeys.MAX_JOIN_ACCURACY_METERS].toFloat(),
    estimateMaxAge = Duration.ofMinutes(settings[SettingKeys.ESTIMATE_MAX_AGE_MINUTES].toLong()),
    errorCorrelation = Duration.ofMillis(
        (settings[SettingKeys.ERROR_CORRELATION_MINUTES] * MILLIS_PER_MINUTE).roundToLong(),
    ),
    maxBridgeGap = Duration.ofMinutes(settings[SettingKeys.MAX_BRIDGE_GAP_MINUTES].toLong()),
    movingConfidence = settings[SettingKeys.MOVING_CONFIDENCE_PERCENT],
    walkingSpeedMetersPerMinute = settings[SettingKeys.WALKING_SPEED_METERS_PER_MINUTE],
    positionReachMinutes = settings[SettingKeys.POSITION_REACH_MINUTES],
    minStopLocs = settings[SettingKeys.MIN_STOP_LOCS],
    jumpSpeedKmh = settings[SettingKeys.JUMP_SPEED_KMH],
)

/** The settings store the significance as a percent (5.0); this is the only place that turns it into a fraction (0.05). */
fun significanceFraction(percent: Double): Double = percent / 100
