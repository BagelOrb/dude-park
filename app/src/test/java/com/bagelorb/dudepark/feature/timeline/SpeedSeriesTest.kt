package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedSeriesTest {
    private val start = Instant.parse("2026-03-10T10:00:00Z")
    private val maxGap = Duration.ofMinutes(5)

    private fun fix(second: Long, latitude: Double, speed: Float? = null) =
        aFix(time = start.plusSeconds(second)).copy(latitude = latitude, longitude = 5.0, speedMetersPerSecond = speed)

    @Test
    fun theRecordedSpeedIsUsedWhenThereIsOne() {
        val series = speedSeries(listOf(fix(0, 52.0, speed = 3f)), maxGap)

        assertEquals(listOf(SpeedPoint(start.toEpochMilli(), 3f)), series)
    }

    @Test
    fun withoutSpeedItIsTheDistanceFromThePreviousLocOverTheTimeBetween() {
        val series = speedSeries(listOf(fix(0, 52.0, speed = 1f), fix(100, 52.001)), maxGap)

        val expected = distanceMeters(52.0, 5.0, 52.001, 5.0) / 100
        assertEquals(expected.toFloat(), series[1].metersPerSecond, 0.001f)
    }

    @Test
    fun aLocAfterARecordingGapOrTheFirstLocHasNoDerivedSpeed() {
        val series = speedSeries(listOf(fix(0, 52.0), fix(400, 52.001), fix(400, 52.002)), maxGap)

        assertEquals(emptyList<SpeedPoint>(), series)
    }
}
