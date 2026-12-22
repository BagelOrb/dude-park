package com.bagelorb.dudepark.core.labels

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Detected
import com.bagelorb.dudepark.domain.labels.DetectedSpan
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class DetectedTrackTest {
    private val start = Instant.parse("2026-03-10T10:00:00Z")
    private fun at(minute: Long) = start.plusSeconds(minute * 60)
    private fun ms(minute: Long) = at(minute).toEpochMilli()
    private val maxAge = Duration.ofMinutes(2)
    private val maxGap = Duration.ofMinutes(5)

    private fun single(minute: Long) = TrackPoint.Single(aFix(time = at(minute)))

    private fun estimate(minute: Long, type: ActivityType) = ActivityEstimate(at(minute), mapOf(type to 90))

    @Test
    fun stopsAndPiecesGetTheirRegionClassAndGapsAreUnknown() {
        val points = listOf(
            TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 5, 10f),
            single(12),
            single(30),
        )
        val estimates = (0..11L).map { estimate(it, if (it < 10) ActivityType.STILL else ActivityType.WALKING) }

        val spans = detectedSpans(points, estimates, maxAge, maxGap)

        assertEquals(
            listOf(
                DetectedSpan(ms(0), ms(10), Detected.STILL),
                DetectedSpan(ms(10), ms(12), Detected.ON_FOOT),
                DetectedSpan(ms(12), ms(30), Detected.UNKNOWN),
            ),
            spans,
        )
    }

    @Test
    fun aLoneLocCoversNothing() {
        assertEquals(emptyList<DetectedSpan>(), detectedSpans(listOf(single(0)), emptyList(), maxAge, maxGap))
    }
}
