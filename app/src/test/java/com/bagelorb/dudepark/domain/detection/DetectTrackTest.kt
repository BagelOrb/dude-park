package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Instant
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** [detectTrack] and [undetectedTrack], the track the map and the Timeline show with merging on and off. */
@Category(TestKind.Logic::class)
class DetectTrackTest {
    private val start = Instant.parse("2026-03-10T12:00:00Z")
    private val stillLocs = (0L until 5L).map { aLoc(time = start.plusSeconds(it * 60)) }
    private val oneInaccurate = listOf(aLoc(accuracyMeters = 400f, time = start), aLoc(accuracyMeters = 5f, time = start.plusSeconds(60)))
    private val showingAll = testDetection.copy(accuracyLimitMeters = null)

    @Test
    fun aStillStretchIsOneStationaryPoint() {
        val points = detectTrack(stillLocs, emptyList(), testDetection)

        assertTrue(points.single() is TrackPoint.Stationary)
    }

    @Test
    fun undetectedEveryLocIsASinglePoint() {
        val points = undetectedTrack(stillLocs, testDetection)

        assertEquals(5, points.count { it is TrackPoint.Single })
    }

    @Test
    fun theInaccurateLocsAreNotShownWithOrWithoutDetection() {
        val expected = listOf(start.plusSeconds(60))

        assertEquals(expected, detectTrack(oneInaccurate, emptyList(), testDetection).map { it.time })
        assertEquals(expected, undetectedTrack(oneInaccurate, testDetection).map { it.time })
    }

    @Test
    fun withoutALimitTheInaccurateLocsStay() {
        assertEquals(2, detectTrack(oneInaccurate, emptyList(), showingAll).size)
        assertEquals(2, undetectedTrack(oneInaccurate, showingAll).size)
    }
}

/** A recompute that a newer setting overtakes is cancelled between locs, not run to the end. */
@Category(TestKind.Logic::class)
class DetectTrackCancellationTest {
    private fun minuteLocs(count: Int) = (0 until count).map { aLoc(time = Instant.ofEpochSecond(60L * it)) }

    @Test
    fun theCancellationCheckStopsTheSegmentationAtOnce() {
        val checks = AtomicInteger()

        assertThrows(CancellationException::class.java) {
            detectTrack(minuteLocs(100), emptyList(), testDetection) {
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
            detectTrack(minuteLocs(10), emptyList(), testDetection) {
                if (checks.incrementAndGet() > segmentation) throw CancellationException()
            }
        }

        assertEquals(segmentation + 1, checks.get())
    }

    @Test
    fun theCancellationCheckStopsTheTrackWithoutDetection() {
        assertThrows(CancellationException::class.java) {
            undetectedTrack(minuteLocs(3), testDetection) { throw CancellationException() }
        }
    }
}
