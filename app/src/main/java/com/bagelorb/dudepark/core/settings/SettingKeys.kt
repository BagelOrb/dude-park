package com.bagelorb.dudepark.core.settings

import java.time.LocalDate

/**
 * The [name] of a setting together with [T], the Kotlin type of its value, so that reading or writing it as another type doesn't
 * compile. The type has to be the one `assets/settings/defaults.json` declares, which a test checks.
 */
class SettingKey<T>(val name: String)

/** The keys code refers to. Their definitions (type, range, default) are in `assets/settings/defaults.json`. */
object SettingKeys {
    val LOC_INTERVAL_SECONDS = SettingKey<Int>("tracking.fixIntervalSeconds")
    val ACTIVITY_INTERVAL_SECONDS = SettingKey<Int>("tracking.activityIntervalSeconds")
    val BACKUP_INTERVAL_MINUTES = SettingKey<Int>("tracking.backupIntervalMinutes")
    val GPS_SEARCH_TIMEOUT_SECONDS = SettingKey<Int>("tracking.gpsSearchTimeoutSeconds")

    val BACKUP_AFTER_EDIT_SECONDS = SettingKey<Int>("tracking.backupAfterEditSeconds")

    val MAP_TIME_RANGE = SettingKey<String>("map.timeRange")
    val MAP_CUSTOM_FIRST_DAY = SettingKey<LocalDate?>("map.customFirstDay")
    val MAP_CUSTOM_LAST_DAY = SettingKey<LocalDate?>("map.customLastDay")
    val MAP_HIDE_INACCURATE = SettingKey<Boolean>("map.hideInaccurate")
    val MAP_MERGE_STATIONARY = SettingKey<Boolean>("map.mergeStationary")
    val MAP_SHOW_LEGEND = SettingKey<Boolean>("map.showLegend")
    val MAP_SHOW_LABELS = SettingKey<Boolean>("map.showLabels")
    val MAP_SHOW_DETECTION = SettingKey<Boolean>("map.showDetection")
    val MAP_SHOW_DISAGREEMENT = SettingKey<Boolean>("map.showDisagreement")
    val MAP_SHOW_PARKING = SettingKey<Boolean>("map.showParking")
    val MAP_SHOW_SEGMENTS = SettingKey<Boolean>("map.showSegments")
    val MAP_SHOW_PARK_PINS = SettingKey<Boolean>("map.showParkPins")
    val MAP_SHOW_RAW_DATA = SettingKey<Boolean>("map.showRawData")

    val PINS_AUTOMATIC = SettingKey<Boolean>("pins.automatic")
    val PINS_VEHICLE_ICON = SettingKey<String>("pins.vehicleIcon")
    val PINS_VEHICLE_COLOR = SettingKey<String>("pins.vehicleColor")
    val PINS_BICYCLE_ICON = SettingKey<String>("pins.bicycleIcon")
    val PINS_BICYCLE_COLOR = SettingKey<String>("pins.bicycleColor")
    val PINS_NEAR_METERS = SettingKey<Int>("pins.nearMeters")
    val PINS_MIN_TRIP_METERS = SettingKey<Int>("pins.minTripMeters")
    val PINS_MIN_STOP_MINUTES = SettingKey<Int>("pins.minStopMinutes")
    val PINS_WALK_METERS_PER_MINUTE = SettingKey<Int>("pins.walkMetersPerMinute")
    val PINS_CATCH_UP_HOURS = SettingKey<Int>("pins.catchUpHours")

    val ACCURACY_LIMIT_METERS = SettingKey<Int>("detection.accuracyLimitMeters")
    val SIGNIFICANCE_PERCENT = SettingKey<Double>("detection.significancePercent")
    val MAX_GAP_MINUTES = SettingKey<Int>("detection.maxGapMinutes")
    val MAX_JOIN_ACCURACY_METERS = SettingKey<Int>("detection.maxJoinAccuracyMeters")
    val ESTIMATE_MAX_AGE_MINUTES = SettingKey<Int>("detection.estimateMaxAgeMinutes")
    val ERROR_CORRELATION_MINUTES = SettingKey<Double>("detection.errorCorrelationMinutes")
    val MAX_BRIDGE_GAP_MINUTES = SettingKey<Int>("detection.maxBridgeGapMinutes")
    val MOVING_CONFIDENCE_PERCENT = SettingKey<Int>("detection.movingConfidencePercent")
    val WALKING_SPEED_METERS_PER_MINUTE = SettingKey<Int>("detection.walkingSpeedMetersPerMinute")
    val POSITION_REACH_MINUTES = SettingKey<Int>("detection.positionReachMinutes")
    val MIN_STOP_LOCS = SettingKey<Int>("detection.minStopLocs")

    /** The keys of the map filters: view state of this phone, which an import from another phone never changes. */
    const val MAP_PREFIX = "map."
}
