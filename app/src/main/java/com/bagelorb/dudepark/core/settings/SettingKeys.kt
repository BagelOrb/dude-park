package com.bagelorb.dudepark.core.settings

import java.time.LocalDate

/**
 * The [name] of a setting together with [T], the Kotlin type of its value, so that reading or writing it as another type doesn't
 * compile. The type has to be the one `assets/settings/defaults.json` declares, which a test checks.
 */
class SettingKey<T>(val name: String)

/** The keys code refers to. Their definitions (type, range, default) are in `assets/settings/defaults.json`. */
object SettingKeys {
    val RESUME_AFTER_RESTART = SettingKey<Boolean>("tracking.resumeAfterRestart")
    val LOC_INTERVAL_SECONDS = SettingKey<Int>("tracking.fixIntervalSeconds")
    val ACTIVITY_INTERVAL_SECONDS = SettingKey<Int>("tracking.activityIntervalSeconds")
    val STILL_MINUTES = SettingKey<Int>("tracking.stillMinutes")
    val NO_LOCS_MINUTES = SettingKey<Int>("tracking.noLocsMinutes")
    val STILL_CONFIDENCE_PERCENT = SettingKey<Int>("tracking.stillConfidencePercent")
    val BACKUP_INTERVAL_MINUTES = SettingKey<Int>("tracking.backupIntervalMinutes")
    val GPS_SEARCH_TIMEOUT_SECONDS = SettingKey<Int>("tracking.gpsSearchTimeoutSeconds")

    val BACKUP_AFTER_EDIT_SECONDS = SettingKey<Int>("tracking.backupAfterEditSeconds")
    val BACKUP_DAYS = SettingKey<Int>("tracking.backupDays")
    val BACKUP_MUCH_LESS_PERCENT = SettingKey<Int>("tracking.backupMuchLessPercent")

    val MAP_TIME_RANGE = SettingKey<String>("map.timeRange")
    val MAP_CUSTOM_FIRST_DAY = SettingKey<LocalDate?>("map.customFirstDay")
    val MAP_CUSTOM_LAST_DAY = SettingKey<LocalDate?>("map.customLastDay")
    val MAP_HIDE_INACCURATE = SettingKey<Boolean>("map.hideInaccurate")
    val MAP_MERGE_STATIONARY = SettingKey<Boolean>("map.mergeStationary")
    val MAP_SHOW_LEGEND = SettingKey<Boolean>("map.showLegend")
    val MAP_SHOW_DETECTION = SettingKey<Boolean>("map.showDetection")
    val MAP_SHOW_PARKING = SettingKey<Boolean>("map.showParking")
    val MAP_SHOW_SEGMENTS = SettingKey<Boolean>("map.showSegments")
    val MAP_SHOW_PARK_PINS = SettingKey<Boolean>("map.showParkPins")
    val MAP_SHOW_RAW_DATA = SettingKey<Boolean>("map.showRawData")
    val MAP_STREETS_PATIENCE_SECONDS = SettingKey<Int>("map.streetsPatienceSeconds")
    val MAP_STREETS_BRIEF_PATIENCE_SECONDS = SettingKey<Int>("map.streetsBriefPatienceSeconds")
    val MAP_STREETS_TIMEOUT_SECONDS = SettingKey<Int>("map.streetsTimeoutSeconds")
    val MAP_STREETS_RETRY_SECONDS = SettingKey<Int>("map.streetsRetrySeconds")

    val PINS_AUTOMATIC = SettingKey<Boolean>("pins.automatic")
    val PINS_NOTIFY = SettingKey<Boolean>("pins.notify")
    val PINS_SHOW_GUESSES = SettingKey<Boolean>("pins.showGuesses")
    val PINS_ASK_ABOUT_GUESSES = SettingKey<Boolean>("pins.askAboutGuesses")
    val PINS_VEHICLE_ICON = SettingKey<String>("pins.vehicleIcon")
    val PINS_VEHICLE_COLOR = SettingKey<String>("pins.vehicleColor")
    val PINS_BICYCLE_ICON = SettingKey<String>("pins.bicycleIcon")
    val PINS_BICYCLE_COLOR = SettingKey<String>("pins.bicycleColor")
    val PINS_TAKE_METERS = SettingKey<Int>("pins.takeMeters")
    val PINS_NEAR_METERS = SettingKey<Int>("pins.nearMeters")
    val PINS_MIN_TRIP_METERS = SettingKey<Int>("pins.minTripMeters")
    val PINS_MIN_STOP_MINUTES = SettingKey<Int>("pins.minStopMinutes")
    val PINS_NOTIFY_LATE_MINUTES = SettingKey<Int>("pins.notifyLateMinutes")
    val PINS_WALK_METERS_PER_MINUTE = SettingKey<Int>("pins.walkMetersPerMinute")
    val PINS_RUN_METERS_PER_MINUTE = SettingKey<Int>("pins.runMetersPerMinute")
    val PINS_ESTIMATE_LAG_MINUTES = SettingKey<Int>("pins.estimateLagMinutes")
    val PINS_LATE_START_WALK_MINUTES = SettingKey<Int>("pins.lateStartWalkMinutes")
    val PINS_CATCH_UP_HOURS = SettingKey<Int>("pins.catchUpHours")
    val PINS_CANDIDATE_HOURS = SettingKey<Int>("pins.candidateHours")
    val PINS_GUESS_DAYS = SettingKey<Int>("pins.guessDays")
    val PINS_ADD_MAP_METERS = SettingKey<Int>("pins.addMapMeters")
    val PINS_HAND_ACCURACY_METERS = SettingKey<Int>("pins.handAccuracyMeters")
    val PINS_RING_VIEW_RATIO = SettingKey<Double>("pins.ringViewRatio")
    val PINS_VEHICLE_PICTURE_PIXELS = SettingKey<Int>("pins.vehiclePicturePixels")
    val PINS_SPOT_PHOTO_PIXELS = SettingKey<Int>("pins.spotPhotoPixels")
    val PINS_PICTURE_QUALITY = SettingKey<Int>("pins.pictureQuality")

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
    val JUMP_SPEED_KMH = SettingKey<Int>("detection.jumpSpeedKmh")

    val STILL_SPEED_SPREAD_KMH = SettingKey<Double>("classification.stillSpeedSpreadKmh")
    val ON_FOOT_SPEED_KMH = SettingKey<Double>("classification.onFootSpeedKmh")
    val ON_FOOT_SPEED_SPREAD_KMH = SettingKey<Double>("classification.onFootSpeedSpreadKmh")
    val BICYCLE_SPEED_KMH = SettingKey<Double>("classification.bicycleSpeedKmh")
    val BICYCLE_SPEED_SPREAD_KMH = SettingKey<Double>("classification.bicycleSpeedSpreadKmh")
    val VEHICLE_SPEED_KMH = SettingKey<Double>("classification.vehicleSpeedKmh")
    val VEHICLE_SPEED_SPREAD_KMH = SettingKey<Double>("classification.vehicleSpeedSpreadKmh")
    val ON_FOOT_STANDSTILL_PERCENT = SettingKey<Int>("classification.onFootStandstillPercent")
    val BICYCLE_STANDSTILL_PERCENT = SettingKey<Int>("classification.bicycleStandstillPercent")
    val VEHICLE_STANDSTILL_PERCENT = SettingKey<Int>("classification.vehicleStandstillPercent")
    val SPEED_OUTLIER_PERCENT = SettingKey<Double>("classification.speedOutlierPercent")
    val MAX_SPEED_KMH = SettingKey<Double>("classification.maxSpeedKmh")
    val DEFAULT_SPEED_ACCURACY_KMH = SettingKey<Double>("classification.defaultSpeedAccuracyKmh")
    val DEFAULT_ACCURACY_METERS = SettingKey<Int>("classification.defaultAccuracyMeters")
    val SPEED_WEIGHT_PERCENT = SettingKey<Int>("classification.speedWeightPercent")
    val DISTANCE_WEIGHT_PERCENT = SettingKey<Int>("classification.distanceWeightPercent")
    val ESTIMATE_WEIGHT_PERCENT = SettingKey<Int>("classification.estimateWeightPercent")
    val ESTIMATE_FLOOR_PERCENT = SettingKey<Double>("classification.estimateFloorPercent")
    val EVIDENCE_MINUTES = SettingKey<Double>("classification.evidenceMinutes")
    val DISTANCE_WINDOW_MINUTES = SettingKey<Double>("classification.distanceWindowMinutes")
    val TYPICAL_PERIOD_MINUTES = SettingKey<Int>("classification.typicalPeriodMinutes")
    val DIRECT_RIDE_CHANGE_PERCENT = SettingKey<Double>("classification.directRideChangePercent")
    val MIN_PERIOD_MINUTES = SettingKey<Double>("classification.minPeriodMinutes")

    val BATTERY_CAPACITY_MAH = SettingKey<Int>("battery.capacityMah")
    val BATTERY_MAH_PER_LOC = SettingKey<Double>("battery.mahPerLoc")
    val BATTERY_MAH_PER_ESTIMATE = SettingKey<Double>("battery.mahPerEstimate")

    val DEVELOPER_MODE = SettingKey<Boolean>("app.developerMode")

    /** The keys of the map filters: view state of this phone, which an import from another phone never changes. */
    const val MAP_PREFIX = "map."
}
