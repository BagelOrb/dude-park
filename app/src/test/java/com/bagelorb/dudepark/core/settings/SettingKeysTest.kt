package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.lang.reflect.ParameterizedType
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SettingKeysTest {
    /** A constant of [SettingKeys], the name an installed app stores it under, and whether its type takes null. */
    private class Pin(val key: SettingKey<*>, val storedName: String, val nullable: Boolean)

    private inline fun <reified T> pin(key: SettingKey<T>, storedName: String) = Pin(key, storedName, null is T)

    /** Written out and never derived: a name is what stored values are found by, so it must not change or move to another constant. */
    private val pins = listOf(
        pin(SettingKeys.RESUME_AFTER_RESTART, "tracking.resumeAfterRestart"),
        pin(SettingKeys.LOC_INTERVAL_SECONDS, "tracking.fixIntervalSeconds"),
        pin(SettingKeys.ACTIVITY_INTERVAL_SECONDS, "tracking.activityIntervalSeconds"),
        pin(SettingKeys.SPARSE_INTERVAL_SECONDS, "tracking.sparseIntervalSeconds"),
        pin(SettingKeys.FAST_KMH, "tracking.fastKmh"),
        pin(SettingKeys.STEADY_MINUTES, "tracking.steadyMinutes"),
        pin(SettingKeys.STAY_MINUTES, "tracking.stayMinutes"),
        pin(SettingKeys.STILL_MINUTES, "tracking.stillMinutes"),
        pin(SettingKeys.NO_LOCS_MINUTES, "tracking.noLocsMinutes"),
        pin(SettingKeys.STILL_CONFIDENCE_PERCENT, "tracking.stillConfidencePercent"),
        pin(SettingKeys.FULL_BACKUP_HOURS, "tracking.fullBackupHours"),
        pin(SettingKeys.BACKUP_RETRY_MINUTES, "tracking.backupRetryMinutes"),
        pin(SettingKeys.GPS_SEARCH_TIMEOUT_SECONDS, "tracking.gpsSearchTimeoutSeconds"),
        pin(SettingKeys.BACKUP_AFTER_EDIT_SECONDS, "tracking.backupAfterEditSeconds"),
        pin(SettingKeys.BACKUP_DAYS, "tracking.backupDays"),
        pin(SettingKeys.BACKUP_MUCH_LESS_PERCENT, "tracking.backupMuchLessPercent"),
        pin(SettingKeys.MAP_TIME_RANGE, "map.timeRange"),
        pin(SettingKeys.MAP_CUSTOM_FIRST_DAY, "map.customFirstDay"),
        pin(SettingKeys.MAP_CUSTOM_LAST_DAY, "map.customLastDay"),
        pin(SettingKeys.MAP_HIDE_INACCURATE, "map.hideInaccurate"),
        pin(SettingKeys.MAP_MERGE_STATIONARY, "map.mergeStationary"),
        pin(SettingKeys.MAP_SHOW_LEGEND, "map.showLegend"),
        pin(SettingKeys.MAP_SHOW_DETECTION, "map.showDetection"),
        pin(SettingKeys.MAP_SHOW_PARKING, "map.showParking"),
        pin(SettingKeys.MAP_SHOW_SEGMENTS, "map.showSegments"),
        pin(SettingKeys.MAP_SHOW_PARK_PINS, "map.showParkPins"),
        pin(SettingKeys.MAP_SHOW_RAW_DATA, "map.showRawData"),
        pin(SettingKeys.MAP_STREETS_PATIENCE_SECONDS, "map.streetsPatienceSeconds"),
        pin(SettingKeys.MAP_STREETS_BRIEF_PATIENCE_SECONDS, "map.streetsBriefPatienceSeconds"),
        pin(SettingKeys.MAP_STREETS_TIMEOUT_SECONDS, "map.streetsTimeoutSeconds"),
        pin(SettingKeys.MAP_STREETS_RETRY_SECONDS, "map.streetsRetrySeconds"),
        pin(SettingKeys.PINS_AUTOMATIC, "pins.automatic"),
        pin(SettingKeys.PINS_NOTIFY, "pins.notify"),
        pin(SettingKeys.PINS_SHOW_GUESSES, "pins.showGuesses"),
        pin(SettingKeys.PINS_VEHICLE_ICON, "pins.vehicleIcon"),
        pin(SettingKeys.PINS_VEHICLE_COLOR, "pins.vehicleColor"),
        pin(SettingKeys.PINS_BICYCLE_ICON, "pins.bicycleIcon"),
        pin(SettingKeys.PINS_BICYCLE_COLOR, "pins.bicycleColor"),
        pin(SettingKeys.PINS_TAKE_METERS, "pins.takeMeters"),
        pin(SettingKeys.PINS_NEAR_METERS, "pins.nearMeters"),
        pin(SettingKeys.PINS_MIN_TRIP_METERS, "pins.minTripMeters"),
        pin(SettingKeys.PINS_MIN_STOP_MINUTES, "pins.minStopMinutes"),
        pin(SettingKeys.PINS_NOTIFY_LATE_MINUTES, "pins.notifyLateMinutes"),
        pin(SettingKeys.PINS_WALK_METERS_PER_MINUTE, "pins.walkMetersPerMinute"),
        pin(SettingKeys.PINS_RUN_METERS_PER_MINUTE, "pins.runMetersPerMinute"),
        pin(SettingKeys.PINS_ESTIMATE_LAG_MINUTES, "pins.estimateLagMinutes"),
        pin(SettingKeys.PINS_LATE_START_WALK_MINUTES, "pins.lateStartWalkMinutes"),
        pin(SettingKeys.PINS_CATCH_UP_HOURS, "pins.catchUpHours"),
        pin(SettingKeys.PINS_CANDIDATE_HOURS, "pins.candidateHours"),
        pin(SettingKeys.PINS_GUESS_DAYS, "pins.guessDays"),
        pin(SettingKeys.PINS_HISTORY_TRIPS, "pins.historyTrips"),
        pin(SettingKeys.PINS_ADD_MAP_METERS, "pins.addMapMeters"),
        pin(SettingKeys.PINS_HAND_ACCURACY_METERS, "pins.handAccuracyMeters"),
        pin(SettingKeys.PINS_RING_VIEW_RATIO, "pins.ringViewRatio"),
        pin(SettingKeys.PINS_ASK_ABOUT_GUESSES, "pins.askAboutGuesses"),
        pin(SettingKeys.PINS_VEHICLE_PICTURE_PIXELS, "pins.vehiclePicturePixels"),
        pin(SettingKeys.PINS_SPOT_PHOTO_PIXELS, "pins.spotPhotoPixels"),
        pin(SettingKeys.PINS_PICTURE_QUALITY, "pins.pictureQuality"),
        pin(SettingKeys.BATTERY_CAPACITY_MAH, "battery.capacityMah"),
        pin(SettingKeys.BATTERY_MAH_PER_LOC, "battery.mahPerLoc"),
        pin(SettingKeys.BATTERY_MAH_PER_ESTIMATE, "battery.mahPerEstimate"),
        pin(SettingKeys.DEVELOPER_MODE, "app.developerMode"),
        pin(SettingKeys.ACCURACY_LIMIT_METERS, "detection.accuracyLimitMeters"),
        pin(SettingKeys.SIGNIFICANCE_PERCENT, "detection.significancePercent"),
        pin(SettingKeys.MAX_GAP_MINUTES, "detection.maxGapMinutes"),
        pin(SettingKeys.MAX_JOIN_ACCURACY_METERS, "detection.maxJoinAccuracyMeters"),
        pin(SettingKeys.ESTIMATE_MAX_AGE_MINUTES, "detection.estimateMaxAgeMinutes"),
        pin(SettingKeys.ERROR_CORRELATION_MINUTES, "detection.errorCorrelationMinutes"),
        pin(SettingKeys.MAX_BRIDGE_GAP_MINUTES, "detection.maxBridgeGapMinutes"),
        pin(SettingKeys.MOVING_CONFIDENCE_PERCENT, "detection.movingConfidencePercent"),
        pin(SettingKeys.WALKING_SPEED_METERS_PER_MINUTE, "detection.walkingSpeedMetersPerMinute"),
        pin(SettingKeys.POSITION_REACH_MINUTES, "detection.positionReachMinutes"),
        pin(SettingKeys.MIN_STOP_LOCS, "detection.minStopLocs"),
        pin(SettingKeys.JUMP_SPEED_KMH, "detection.jumpSpeedKmh"),
        pin(SettingKeys.STILL_SPEED_SPREAD_KMH, "classification.stillSpeedSpreadKmh"),
        pin(SettingKeys.ON_FOOT_SPEED_KMH, "classification.onFootSpeedKmh"),
        pin(SettingKeys.ON_FOOT_SPEED_SPREAD_KMH, "classification.onFootSpeedSpreadKmh"),
        pin(SettingKeys.BICYCLE_SPEED_KMH, "classification.bicycleSpeedKmh"),
        pin(SettingKeys.BICYCLE_SPEED_SPREAD_KMH, "classification.bicycleSpeedSpreadKmh"),
        pin(SettingKeys.VEHICLE_SPEED_KMH, "classification.vehicleSpeedKmh"),
        pin(SettingKeys.VEHICLE_SPEED_SPREAD_KMH, "classification.vehicleSpeedSpreadKmh"),
        pin(SettingKeys.ON_FOOT_STANDSTILL_PERCENT, "classification.onFootStandstillPercent"),
        pin(SettingKeys.BICYCLE_STANDSTILL_PERCENT, "classification.bicycleStandstillPercent"),
        pin(SettingKeys.VEHICLE_STANDSTILL_PERCENT, "classification.vehicleStandstillPercent"),
        pin(SettingKeys.SPEED_OUTLIER_PERCENT, "classification.speedOutlierPercent"),
        pin(SettingKeys.MAX_SPEED_KMH, "classification.maxSpeedKmh"),
        pin(SettingKeys.DEFAULT_SPEED_ACCURACY_KMH, "classification.defaultSpeedAccuracyKmh"),
        pin(SettingKeys.DEFAULT_ACCURACY_METERS, "classification.defaultAccuracyMeters"),
        pin(SettingKeys.SPEED_WEIGHT_PERCENT, "classification.speedWeightPercent"),
        pin(SettingKeys.DISTANCE_WEIGHT_PERCENT, "classification.distanceWeightPercent"),
        pin(SettingKeys.ESTIMATE_WEIGHT_PERCENT, "classification.estimateWeightPercent"),
        pin(SettingKeys.ESTIMATE_FLOOR_PERCENT, "classification.estimateFloorPercent"),
        pin(SettingKeys.EVIDENCE_MINUTES, "classification.evidenceMinutes"),
        pin(SettingKeys.DISTANCE_WINDOW_MINUTES, "classification.distanceWindowMinutes"),
        pin(SettingKeys.TYPICAL_PERIOD_MINUTES, "classification.typicalPeriodMinutes"),
        pin(SettingKeys.DIRECT_RIDE_CHANGE_PERCENT, "classification.directRideChangePercent"),
        pin(SettingKeys.MIN_PERIOD_MINUTES, "classification.minPeriodMinutes"),
    )

    /** Every [SettingKey] of [SettingKeys] by name, with the type argument it was declared with (kept in the field's signature). */
    private val declared: List<Pair<String, Class<*>>> = SettingKeys::class.java.declaredFields
        .filter { it.type == SettingKey::class.java }
        .map { field ->
            field.isAccessible = true
            val key = field.get(SettingKeys) as SettingKey<*>
            key.name to (field.genericType as ParameterizedType).actualTypeArguments.single() as Class<*>
        }

    @Test
    fun everyKeyIsDefinedWithTheTypeItIsDeclaredWith() {
        declared.forEach { (name, type) ->
            val expected: Class<*> = when (testSettingsSpec.def(name).type) {
                SettingType.Int -> Int::class.javaObjectType
                SettingType.Double -> Double::class.javaObjectType
                SettingType.Bool -> Boolean::class.javaObjectType
                SettingType.Date -> LocalDate::class.java
                SettingType.Enum -> String::class.java
            }
            assertEquals(name, expected, type)
        }
    }

    @Test
    fun everyConstantHasItsStoredName() {
        pins.forEach { assertEquals(it.storedName, it.key.name) }
        assertEquals("map.", SettingKeys.MAP_PREFIX)
    }

    @Test
    fun everyKeyIsPinned() {
        assertEquals(declared.map { it.first }.sorted(), pins.map { it.storedName }.sorted())
    }

    /** A date can be unset, so its key's type takes null; every other setting always has a value. */
    @Test
    fun onlyDateKeysAreNullable() {
        pins.forEach { assertEquals(it.storedName, testSettingsSpec.def(it.storedName).type == SettingType.Date, it.nullable) }
    }

    /** The code reads every setting of the file, so each one has a key, and only one. */
    @Test
    fun theKeysAreExactlyTheSettingsOfTheDefaultsFile() {
        assertEquals(testSettingsSpec.defs.map { it.key }.sorted(), declared.map { it.first }.sorted())
    }
}
