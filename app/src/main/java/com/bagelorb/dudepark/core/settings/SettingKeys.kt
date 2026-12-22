package com.bagelorb.dudepark.core.settings

/** The keys code refers to. Their definitions (type, range, default) are in `assets/settings/defaults.json`. */
object SettingKeys {
    const val LOC_INTERVAL_SECONDS = "tracking.fixIntervalSeconds"
    const val ACTIVITY_INTERVAL_SECONDS = "tracking.activityIntervalSeconds"
    const val BACKUP_INTERVAL_MINUTES = "tracking.backupIntervalMinutes"
    const val GPS_SEARCH_TIMEOUT_SECONDS = "tracking.gpsSearchTimeoutSeconds"

    const val BACKUP_AFTER_EDIT_SECONDS = "tracking.backupAfterEditSeconds"

    const val MAP_TIME_RANGE = "map.timeRange"
    const val MAP_CUSTOM_FIRST_DAY = "map.customFirstDay"
    const val MAP_CUSTOM_LAST_DAY = "map.customLastDay"
    const val MAP_HIDE_INACCURATE = "map.hideInaccurate"
    const val MAP_MERGE_STATIONARY = "map.mergeStationary"
    const val MAP_SHOW_LEGEND = "map.showLegend"
    const val MAP_SHOW_LABELS = "map.showLabels"
    const val MAP_SHOW_DETECTION = "map.showDetection"
    const val MAP_SHOW_DISAGREEMENT = "map.showDisagreement"
    const val MAP_SHOW_PARKING = "map.showParking"
    const val MAP_SHOW_SEGMENTS = "map.showSegments"

    const val ACCURACY_LIMIT_METERS = "detection.accuracyLimitMeters"
    const val SIGNIFICANCE_PERCENT = "detection.significancePercent"
    const val MAX_GAP_MINUTES = "detection.maxGapMinutes"
    const val MAX_JOIN_ACCURACY_METERS = "detection.maxJoinAccuracyMeters"
    const val ESTIMATE_MAX_AGE_MINUTES = "detection.estimateMaxAgeMinutes"
    const val ERROR_CORRELATION_MINUTES = "detection.errorCorrelationMinutes"
    const val MAX_BRIDGE_GAP_MINUTES = "detection.maxBridgeGapMinutes"
    const val MOVING_CONFIDENCE_PERCENT = "detection.movingConfidencePercent"
    const val WALKING_SPEED_METERS_PER_MINUTE = "detection.walkingSpeedMetersPerMinute"
    const val POSITION_REACH_MINUTES = "detection.positionReachMinutes"
    const val MIN_STOP_LOCS = "detection.minStopLocs"

    /** The keys of the map filters: view state of this phone, which an import from another phone never changes. */
    const val MAP_PREFIX = "map."
}
