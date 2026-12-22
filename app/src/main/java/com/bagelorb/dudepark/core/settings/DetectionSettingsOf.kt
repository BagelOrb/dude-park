package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.domain.detection.DetectionSettings
import java.time.Duration
import kotlin.math.roundToLong

private const val MILLIS_PER_MINUTE = 60_000

/** What the detection code takes from the [settings]. */
fun detectionSettingsOf(settings: Settings) = DetectionSettings(
    accuracyLimitMeters = settings.int(SettingKeys.ACCURACY_LIMIT_METERS).toFloat()
        .takeIf { settings.bool(SettingKeys.MAP_HIDE_INACCURATE) },
    significance = significanceFraction(settings.double(SettingKeys.SIGNIFICANCE_PERCENT)),
    maxGap = Duration.ofMinutes(settings.int(SettingKeys.MAX_GAP_MINUTES).toLong()),
    maxJoinAccuracyMeters = settings.int(SettingKeys.MAX_JOIN_ACCURACY_METERS).toFloat(),
    estimateMaxAge = Duration.ofMinutes(settings.int(SettingKeys.ESTIMATE_MAX_AGE_MINUTES).toLong()),
    errorCorrelation = Duration.ofMillis(
        (settings.double(SettingKeys.ERROR_CORRELATION_MINUTES) * MILLIS_PER_MINUTE).roundToLong(),
    ),
    maxBridgeGap = Duration.ofMinutes(settings.int(SettingKeys.MAX_BRIDGE_GAP_MINUTES).toLong()),
    movingConfidence = settings.int(SettingKeys.MOVING_CONFIDENCE_PERCENT),
    walkingSpeedMetersPerMinute = settings.int(SettingKeys.WALKING_SPEED_METERS_PER_MINUTE),
    positionReachMinutes = settings.int(SettingKeys.POSITION_REACH_MINUTES),
    minStopLocs = settings.int(SettingKeys.MIN_STOP_LOCS),
)

/** The settings store the significance as a percent (5.0); this is the only place that turns it into a fraction (0.05). */
fun significanceFraction(percent: Double): Double = percent / 100
