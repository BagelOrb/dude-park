package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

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

    private fun thinned(points: List<SpeedPoint>, bucketMillis: Long, maxGapMillis: Long = 1_000_000): List<Triple<Long, Float, Boolean>> {
        val drawn = mutableListOf<Triple<Long, Float, Boolean>>()
        points.forEachThinned(0, Long.MAX_VALUE, bucketMillis, maxGapMillis) { time, speed, joined -> drawn += Triple(time, speed, joined) }
        return drawn
    }

    @Test
    fun oneFastestPointIsDrawnPerPixel() {
        val points = listOf(SpeedPoint(0, 1f), SpeedPoint(10, 5f), SpeedPoint(20, 2f), SpeedPoint(100, 3f), SpeedPoint(150, 1f))

        assertEquals(listOf(Triple(10L, 5f, false), Triple(100L, 3f, true)), thinned(points, bucketMillis = 100))
    }

    @Test
    fun theLineBreaksAcrossAGapEvenInsideOnePixel() {
        val points = listOf(SpeedPoint(0, 1f), SpeedPoint(60, 2f))

        assertEquals(listOf(Triple(0L, 1f, false), Triple(60L, 2f, false)), thinned(points, bucketMillis = 100, maxGapMillis = 50))
    }
}
