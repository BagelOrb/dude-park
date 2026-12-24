package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.domain.classification.ClassSpeed
import com.bagelorb.dudepark.domain.classification.ClassificationSettings
import java.time.Duration
import kotlin.math.roundToLong

private const val KMH_PER_METER_PER_SECOND = 3.6
private const val MILLIS_PER_MINUTE = 60_000
private const val PERCENT = 100.0

/** What the classification takes from the [settings]; the gap and the estimate age are the ones of [detectionSettingsOf]. */
fun classificationSettingsOf(settings: Settings): ClassificationSettings {
    val detection = detectionSettingsOf(settings)
    fun metersPerSecond(key: SettingKey<Double>) = settings[key] / KMH_PER_METER_PER_SECOND
    fun minutes(value: Double) = Duration.ofMillis((value * MILLIS_PER_MINUTE).roundToLong())
    fun speed(mean: SettingKey<Double>, spread: SettingKey<Double>, standstill: SettingKey<Int>) =
        ClassSpeed(metersPerSecond(mean), metersPerSecond(spread), settings[standstill] / PERCENT)
    return ClassificationSettings(
        stillSpeedSpreadMetersPerSecond = metersPerSecond(SettingKeys.STILL_SPEED_SPREAD_KMH),
        onFoot = speed(SettingKeys.ON_FOOT_SPEED_KMH, SettingKeys.ON_FOOT_SPEED_SPREAD_KMH, SettingKeys.ON_FOOT_STANDSTILL_PERCENT),
        bicycle = speed(SettingKeys.BICYCLE_SPEED_KMH, SettingKeys.BICYCLE_SPEED_SPREAD_KMH, SettingKeys.BICYCLE_STANDSTILL_PERCENT),
        vehicle = speed(SettingKeys.VEHICLE_SPEED_KMH, SettingKeys.VEHICLE_SPEED_SPREAD_KMH, SettingKeys.VEHICLE_STANDSTILL_PERCENT),
        outlierFraction = settings[SettingKeys.SPEED_OUTLIER_PERCENT] / PERCENT,
        maxSpeedMetersPerSecond = metersPerSecond(SettingKeys.MAX_SPEED_KMH),
        defaultSpeedAccuracyMetersPerSecond = metersPerSecond(SettingKeys.DEFAULT_SPEED_ACCURACY_KMH),
        defaultAccuracyMeters = settings[SettingKeys.DEFAULT_ACCURACY_METERS].toDouble(),
        speedWeight = settings[SettingKeys.SPEED_WEIGHT_PERCENT] / PERCENT,
        distanceWeight = settings[SettingKeys.DISTANCE_WEIGHT_PERCENT] / PERCENT,
        estimateWeight = settings[SettingKeys.ESTIMATE_WEIGHT_PERCENT] / PERCENT,
        estimateFloor = settings[SettingKeys.ESTIMATE_FLOOR_PERCENT] / PERCENT,
        evidenceTime = minutes(settings[SettingKeys.EVIDENCE_MINUTES]),
        distanceWindow = minutes(settings[SettingKeys.DISTANCE_WINDOW_MINUTES]),
        typicalPeriod = Duration.ofMinutes(settings[SettingKeys.TYPICAL_PERIOD_MINUTES].toLong()),
        directRideChange = settings[SettingKeys.DIRECT_RIDE_CHANGE_PERCENT] / PERCENT,
        minPeriod = minutes(settings[SettingKeys.MIN_PERIOD_MINUTES]),
        maxGap = detection.maxGap,
        estimateMaxAge = detection.estimateMaxAge,
    )
}
