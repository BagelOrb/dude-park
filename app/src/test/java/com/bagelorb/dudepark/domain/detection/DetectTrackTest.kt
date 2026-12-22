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

/** A recompute that a newer setting overtakes is cancelled between locs, not run to the end. */
class DetectTrackCancellationTest {
    @org.junit.Test
    fun theCancellationCheckStopsTheSegmentationAtOnce() {
        val checks = java.util.concurrent.atomic.AtomicInteger()
        val fixes = (0 until 100).map { com.bagelorb.dudepark.core.testing.aFix(time = java.time.Instant.ofEpochSecond(60L * it)) }

        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java) {
            detectTrack(fixes, emptyList(), com.bagelorb.dudepark.core.testing.testDetection, mergeStationary = true, hideInaccurate = true) {
                checks.incrementAndGet()
                throw java.util.concurrent.CancellationException()
            }
        }

        // The values of ρ run in parallel: each of those that started gives up at its first check.
        org.junit.Assert.assertTrue("${checks.get()} checks", checks.get() in 1..RHO_GRID.size)
    }

    /** The segmentation checks once per end of at least 3 locs and per ρ; the checks after those are the bridging's. */
    @org.junit.Test
    fun theCancellationCheckAlsoStopsTheBridging() {
        val checks = java.util.concurrent.atomic.AtomicInteger()
        val fixes = (0 until 10).map { com.bagelorb.dudepark.core.testing.aFix(time = java.time.Instant.ofEpochSecond(60L * it)) }
        val segmentation = RHO_GRID.size * 8

        org.junit.Assert.assertThrows(java.util.concurrent.CancellationException::class.java) {
            detectTrack(fixes, emptyList(), com.bagelorb.dudepark.core.testing.testDetection, mergeStationary = true, hideInaccurate = true) {
                if (checks.incrementAndGet() > segmentation) throw java.util.concurrent.CancellationException()
            }
        }

        org.junit.Assert.assertEquals(segmentation + 1, checks.get())
    }
}
