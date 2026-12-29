package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import com.bagelorb.dudepark.domain.classification.ClassSpeed
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ClassificationSettingsTest {
    private val defaults = classificationSettingsOf(Settings.defaults(testSettingsSpec))

    private fun assertSpeed(meanKmh: Double, spreadKmh: Double, standstill: Double, speed: ClassSpeed) {
        assertEquals(meanKmh / 3.6, speed.meanMetersPerSecond, 1e-12)
        assertEquals(spreadKmh / 3.6, speed.spreadMetersPerSecond, 1e-12)
        assertEquals(standstill, speed.standstillFraction, 1e-12)
    }

    @Test
    fun theDefaultSpeedsAreInMetresPerSecondAndFractions() {
        assertSpeed(4.8, 2.0, 0.10, defaults.onFoot)
        assertSpeed(16.0, 6.0, 0.10, defaults.bicycle)
        assertSpeed(45.0, 28.0, 0.15, defaults.vehicle)
        assertEquals(1.0 / 3.6, defaults.stillSpeedSpreadMetersPerSecond, 1e-12)
        assertEquals(200.0 / 3.6, defaults.maxSpeedMetersPerSecond, 1e-12)
        assertEquals(2.0 / 3.6, defaults.defaultSpeedAccuracyMetersPerSecond, 1e-12)
    }

    @Test
    fun percentsAreFractionsAndMinutesAreDurations() {
        assertEquals(0.05, defaults.outlierFraction, 1e-12)
        assertEquals(50.0, defaults.defaultAccuracyMeters, 0.0)
        assertEquals(1.0, defaults.speedWeight, 1e-12)
        assertEquals(1.0, defaults.distanceWeight, 1e-12)
        assertEquals(1.5, defaults.estimateWeight, 1e-12)
        assertEquals(0.05, defaults.estimateFloor, 1e-12)
        assertEquals(Duration.ofMinutes(1), defaults.evidenceTime)
        assertEquals(Duration.ofMinutes(2), defaults.distanceWindow)
        assertEquals(Duration.ofMinutes(20), defaults.typicalPeriod)
        assertEquals(0.02, defaults.directRideChange, 1e-12)
        assertEquals(Duration.ofMinutes(2), defaults.minPeriod)
    }

    @Test
    fun theGapAndTheEstimateAgeAreTheOnesOfDetection() {
        assertEquals(Duration.ofMinutes(5), defaults.maxGap)
        assertEquals(Duration.ofMinutes(2), defaults.estimateMaxAge)
    }

    @Test
    fun changedSettingsReachTheClassificationSettings() {
        val settings = Settings.defaults(testSettingsSpec).withValues(
            mapOf(
                SettingKeys.BICYCLE_SPEED_KMH.name to 18.0,
                SettingKeys.VEHICLE_STANDSTILL_PERCENT.name to 30,
                SettingKeys.DISTANCE_WINDOW_MINUTES.name to 0.5,
                SettingKeys.SPEED_WEIGHT_PERCENT.name to 0,
                SettingKeys.MAX_GAP_MINUTES.name to 9,
            ),
        )!!

        val changed = classificationSettingsOf(settings)

        assertEquals(5.0, changed.bicycle.meanMetersPerSecond, 1e-12)
        assertEquals(0.3, changed.vehicle.standstillFraction, 1e-12)
        assertEquals(Duration.ofSeconds(30), changed.distanceWindow)
        assertEquals(0.0, changed.speedWeight, 0.0)
        assertEquals(Duration.ofMinutes(9), changed.maxGap)
    }

    @Test
    fun everySettingOfTheGroupHasTheRangeOfTheSpec() {
        val ranges = testSettingsSpec.defs.filter { it.group == "classification" }
            .associate { it.key.removePrefix("classification.") to (it.min to it.max) }

        assertEquals(
            mapOf(
                "stillSpeedSpreadKmh" to (0.1 to 10.0),
                "onFootSpeedKmh" to (1.0 to 15.0),
                "onFootSpeedSpreadKmh" to (0.5 to 10.0),
                "bicycleSpeedKmh" to (5.0 to 45.0),
                "bicycleSpeedSpreadKmh" to (1.0 to 20.0),
                "vehicleSpeedKmh" to (10.0 to 200.0),
                "vehicleSpeedSpreadKmh" to (5.0 to 100.0),
                "onFootStandstillPercent" to (0.0 to 90.0),
                "bicycleStandstillPercent" to (0.0 to 90.0),
                "vehicleStandstillPercent" to (0.0 to 90.0),
                "speedOutlierPercent" to (0.1 to 50.0),
                "maxSpeedKmh" to (50.0 to 1000.0),
                "defaultSpeedAccuracyKmh" to (0.1 to 30.0),
                "defaultAccuracyMeters" to (5.0 to 1000.0),
                "speedWeightPercent" to (0.0 to 500.0),
                "distanceWeightPercent" to (0.0 to 500.0),
                "estimateWeightPercent" to (0.0 to 500.0),
                "estimateFloorPercent" to (0.1 to 50.0),
                "evidenceMinutes" to (0.1 to 30.0),
                "distanceWindowMinutes" to (0.0 to 30.0),
                "typicalPeriodMinutes" to (1.0 to 240.0),
                "directRideChangePercent" to (0.1 to 100.0),
                "minPeriodMinutes" to (0.0 to 30.0),
            ),
            ranges,
        )
    }
}
