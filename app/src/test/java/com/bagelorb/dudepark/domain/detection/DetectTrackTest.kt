package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** [detectTrack] and [undetectedTrack], the track the map and the Timeline show with merging on and off. */
class DetectTrackTest {
    private val start = Instant.parse("2026-03-10T12:00:00Z")
    private val stillFixes = (0L until 5L).map { aFix(time = start.plusSeconds(it * 60)) }
    private val oneInaccurate = listOf(aFix(accuracyMeters = 400f, time = start), aFix(accuracyMeters = 5f, time = start.plusSeconds(60)))
    private val showingAll = testDetection.copy(accuracyLimitMeters = null)

    @Test
    fun aStillStretchIsOneStationaryPoint() {
        val points = detectTrack(stillFixes, emptyList(), testDetection)

        assertTrue(points.single() is TrackPoint.Stationary)
    }

    @Test
    fun undetectedEveryFixIsASinglePoint() {
        val points = undetectedTrack(stillFixes, testDetection)

        assertEquals(5, points.count { it is TrackPoint.Single })
    }

    @Test
    fun theInaccurateFixesAreNotShownWithOrWithoutDetection() {
        val expected = listOf(start.plusSeconds(60))

        assertEquals(expected, detectTrack(oneInaccurate, emptyList(), testDetection).map { it.time })
        assertEquals(expected, undetectedTrack(oneInaccurate, testDetection).map { it.time })
    }

    @Test
    fun withoutALimitTheInaccurateFixesStay() {
        assertEquals(2, detectTrack(oneInaccurate, emptyList(), showingAll).size)
        assertEquals(2, undetectedTrack(oneInaccurate, showingAll).size)
    }
}

/** A recompute that a newer setting overtakes is cancelled between locs, not run to the end. */
class DetectTrackCancellationTest {
    private fun minuteFixes(count: Int) = (0 until count).map { aFix(time = Instant.ofEpochSecond(60L * it)) }

    @Test
    fun theCancellationCheckStopsTheSegmentationAtOnce() {
        val checks = AtomicInteger()

        assertThrows(CancellationException::class.java) {
            detectTrack(minuteFixes(100), emptyList(), testDetection) {
                checks.incrementAndGet()
                throw CancellationException()
            }
        }

        // The values of ρ run in parallel: each of those that started gives up at its first check.
        assertTrue("${checks.get()} checks", checks.get() in 1..RHO_GRID.size)
    }

    /** The segmentation checks once per end of at least 3 locs and per ρ; the checks after those are the bridging's. */
    @Test
    fun theCancellationCheckAlsoStopsTheBridging() {
        val checks = AtomicInteger()
        val segmentation = RHO_GRID.size * 8

        assertThrows(CancellationException::class.java) {
            detectTrack(minuteFixes(10), emptyList(), testDetection) {
                if (checks.incrementAndGet() > segmentation) throw CancellationException()
            }
        }

        assertEquals(segmentation + 1, checks.get())
    }

    @Test
    fun theCancellationCheckStopsTheTrackWithoutDetection() {
        assertThrows(CancellationException::class.java) {
            undetectedTrack(minuteFixes(3), testDetection) { throw CancellationException() }
        }
    }
}
