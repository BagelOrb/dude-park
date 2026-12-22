package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.ui.ActivityClass
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.labels.Detected
import com.bagelorb.dudepark.domain.labels.DetectedSpan
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** A Lone loc within a stop's time span follows the stop in the track (T18), so points can lie inside the one before them. */
class LoneLocInStopTest {
    private val maxGap = Duration.ofMinutes(5)
    private val track = listOf(stop(0, 1200, 52.0), loc(60, 52.001), loc(1260, 52.01))

    @Test
    fun theCursorStaysAtTheStopWhileItLasts() {
        assertEquals(GeoPoint(52.0, 5.0), cursorAt(track, 600_000))
        assertEquals(GeoPoint(52.001, 5.0), cursorAt(track, 60_000))
    }

    @Test
    fun theScrubberRunsToTheEndOfTheStop() {
        assertEquals(0L to 1_200_000L, scrubberRange(track.take(2)))
        assertEquals(listOf(GeoPoint(52.0, 5.0)), trackSlice(track.take(2), 600_000, 900_000))
    }

    @Test
    fun theDetectedSpansDoNotOverlap() {
        val drawn = features(track, ActivityClass.VEHICLE, ActivityClass.ON_FOOT)

        assertEquals(
            listOf(DetectedSpan(0, 1_200_000, Detected.STILL), DetectedSpan(1_200_000, 1_260_000, Detected.ON_FOOT)),
            detectionSpans(drawn),
        )
    }

    @Test
    fun thePieceAfterTheLoneLocIsNoRecordingGap() {
        val start = Instant.parse("2026-01-01T10:00:00Z")
        val estimates = listOf(ActivityEstimate(start.plusSeconds(1210), mapOf(ActivityType.IN_VEHICLE to 90)))
        val points = listOf(
            TrackPoint.Stationary(52.0, 5.0, start, start.plusSeconds(1200), 20, 5f),
            TrackPoint.Single(aFix(latitude = 52.001, time = start.plusSeconds(60))),
            TrackPoint.Single(aFix(latitude = 52.01, time = start.plusSeconds(1260))),
        )

        val drawn = buildMapFeatures(points, estimates, Duration.ofMinutes(2), maxGap)

        assertEquals(ActivityClass.VEHICLE, drawn.line.last().activityClass)
    }
}
