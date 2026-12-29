package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class SpeedSeriesTest {
    private val start = Instant.parse("2026-03-10T10:00:00Z")
    private val maxGap = Duration.ofMinutes(5)

    private fun loc(second: Long, latitude: Double, speed: Float? = null) =
        aLoc(time = start.plusSeconds(second)).copy(latitude = latitude, longitude = 5.0, speedMetersPerSecond = speed)

    @Test
    fun theRecordedSpeedIsUsedWhenThereIsOne() {
        val series = speedSeries(listOf(loc(0, 52.0, speed = 3f)), maxGap)

        assertEquals(listOf(SpeedPoint(start.toEpochMilli(), 3f)), series)
    }

    @Test
    fun withoutSpeedItIsTheDistanceFromThePreviousLocOverTheTimeBetween() {
        val series = speedSeries(listOf(loc(0, 52.0, speed = 1f), loc(100, 52.001)), maxGap)

        val expected = distanceMeters(52.0, 5.0, 52.001, 5.0) / 100
        assertEquals(expected.toFloat(), series[1].metersPerSecond, 0.001f)
    }

    @Test
    fun aLocAfterARecordingGapOrTheFirstLocHasNoDerivedSpeed() {
        val series = speedSeries(listOf(loc(0, 52.0), loc(400, 52.001), loc(400, 52.002)), maxGap)

        assertEquals(emptyList<SpeedPoint>(), series)
    }
}
