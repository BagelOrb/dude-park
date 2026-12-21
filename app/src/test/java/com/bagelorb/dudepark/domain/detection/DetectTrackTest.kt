package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** [detectTrack], the one entry point of the detection pipeline that the map and the Timeline both call. */
class DetectTrackTest {
    private val start = Instant.parse("2026-03-10T12:00:00Z")
    private val stillFixes = (0L until 5L).map { aFix(time = start.plusSeconds(it * 60)) }

    @Test
    fun withMergingOnAStillStretchIsOneStationaryPoint() {
        val points = detectTrack(stillFixes, emptyList(), testDetection, mergeStationary = true, hideInaccurate = true)

        assertTrue(points.single() is TrackPoint.Stationary)
    }

    @Test
    fun withMergingOffEveryFixIsASinglePoint() {
        val points = detectTrack(stillFixes, emptyList(), testDetection, mergeStationary = false, hideInaccurate = true)

        assertEquals(5, points.count { it is TrackPoint.Single })
    }

    @Test
    fun withoutMergingHidingDropsTheInaccurateFixes() {
        val fixes = listOf(aFix(accuracyMeters = 400f, time = start), aFix(accuracyMeters = 5f, time = start.plusSeconds(60)))

        val points = detectTrack(fixes, emptyList(), testDetection, mergeStationary = false, hideInaccurate = true)

        assertEquals(listOf(start.plusSeconds(60)), points.map { it.time })
    }

    @Test
    fun withoutHidingTheInaccurateFixesStay() {
        val fixes = listOf(aFix(accuracyMeters = 400f, time = start), aFix(accuracyMeters = 5f, time = start.plusSeconds(60)))

        val points = detectTrack(fixes, emptyList(), testDetection, mergeStationary = false, hideInaccurate = false)

        assertEquals(2, points.size)
    }
}
