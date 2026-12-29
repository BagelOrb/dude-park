package com.bagelorb.dudepark.core.settings

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsSpec
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class DetectionSettingsTest {
    @Test
    fun aPercentIsAFraction() {
        assertEquals(0.05, significanceFraction(5.0), 0.0)
        assertEquals(0.001, significanceFraction(0.1), 0.0)
        assertEquals(0.2, significanceFraction(20.0), 0.0)
    }

    @Test
    fun theDefaultsFileGivesTheDetectionConstantsOfBefore() {
        val detection = detectionSettingsOf(Settings.defaults(testSettingsSpec))

        assertEquals(50f, detection.accuracyLimitMeters)
        assertEquals(0.05, detection.significance, 0.0)
        assertEquals(Duration.ofMinutes(5), detection.maxGap)
        assertEquals(100f, detection.maxJoinAccuracyMeters)
        assertEquals(Duration.ofMinutes(2), detection.estimateMaxAge)
    }

    @Test
    fun theDefaultsFileGivesTheBridgingConstants() {
        val detection = detectionSettingsOf(Settings.defaults(testSettingsSpec))

        assertEquals(Duration.ofMinutes(5), detection.errorCorrelation)
        assertEquals(Duration.ofMinutes(30), detection.maxBridgeGap)
        assertEquals(50, detection.movingConfidence)
    }

    @Test
    fun theDefaultsFileGivesTheSegmentationConstants() {
        val detection = detectionSettingsOf(Settings.defaults(testSettingsSpec))

        assertEquals(80, detection.walkingSpeedMetersPerMinute)
        assertEquals(30, detection.positionReachMinutes)
        assertEquals(5, detection.minStopLocs)
        assertEquals(30, detection.jumpSpeedKmh)
        val minStop = testSettingsSpec.def(SettingKeys.MIN_STOP_LOCS.name)
        assertEquals(3.0 to 30.0, minStop.min to minStop.max)
        val walking = testSettingsSpec.def(SettingKeys.WALKING_SPEED_METERS_PER_MINUTE.name)
        val reach = testSettingsSpec.def(SettingKeys.POSITION_REACH_MINUTES.name)
        assertEquals(20.0 to 200.0, walking.min to walking.max)
        assertEquals(10.0 to 120.0, reach.min to reach.max)
    }

    @Test
    fun withHidingOffThereIsNoAccuracyLimit() {
        val settings = Settings.defaults(testSettingsSpec).withValues(mapOf(SettingKeys.MAP_HIDE_INACCURATE.name to false))!!

        assertNull(detectionSettingsOf(settings).accuracyLimitMeters)
    }

    @Test
    fun aFractionalCorrelationTimeKeepsItsSeconds() {
        val settings = Settings.defaults(testSettingsSpec).withValues(mapOf(SettingKeys.ERROR_CORRELATION_MINUTES.name to 2.5))!!

        assertEquals(Duration.ofSeconds(150), detectionSettingsOf(settings).errorCorrelation)
    }

    @Test
    fun changedSettingsReachTheDetectionSettings() {
        val settings = Settings.defaults(testSettingsSpec).withValues(
            mapOf(
                SettingKeys.ACCURACY_LIMIT_METERS.name to 80,
                SettingKeys.SIGNIFICANCE_PERCENT.name to 1.0,
                SettingKeys.MAX_GAP_MINUTES.name to 10,
                SettingKeys.MAX_JOIN_ACCURACY_METERS.name to 150,
                SettingKeys.ESTIMATE_MAX_AGE_MINUTES.name to 4,
                SettingKeys.ERROR_CORRELATION_MINUTES.name to 8.0,
                SettingKeys.MAX_BRIDGE_GAP_MINUTES.name to 45,
                SettingKeys.MOVING_CONFIDENCE_PERCENT.name to 70,
                SettingKeys.WALKING_SPEED_METERS_PER_MINUTE.name to 90,
                SettingKeys.POSITION_REACH_MINUTES.name to 45,
                SettingKeys.MIN_STOP_LOCS.name to 7,
                SettingKeys.JUMP_SPEED_KMH.name to 60,
            ),
        )!!

        val detection = detectionSettingsOf(settings)

        assertEquals(80f, detection.accuracyLimitMeters)
        assertEquals(0.01, detection.significance, 0.0)
        assertEquals(Duration.ofMinutes(10), detection.maxGap)
        assertEquals(150f, detection.maxJoinAccuracyMeters)
        assertEquals(Duration.ofMinutes(4), detection.estimateMaxAge)
        assertEquals(Duration.ofMinutes(8), detection.errorCorrelation)
        assertEquals(Duration.ofMinutes(45), detection.maxBridgeGap)
        assertEquals(70, detection.movingConfidence)
        assertEquals(90, detection.walkingSpeedMetersPerMinute)
        assertEquals(45, detection.positionReachMinutes)
        assertEquals(7, detection.minStopLocs)
        assertEquals(60, detection.jumpSpeedKmh)
    }
}
