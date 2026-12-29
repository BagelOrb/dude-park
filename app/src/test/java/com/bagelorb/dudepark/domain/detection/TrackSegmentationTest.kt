package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Instant
import java.util.Random
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** [segmentTrack]: which locs are fitted, the blocks and the segments, on real locs (docs/specs/track-segmentation.md). */
@Category(TestKind.Logic::class)
class TrackSegmentationTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    private fun loc(metersNorth: Double, minutes: Double, accuracy: Float? = 5f, metersEast: Double = 0.0) = aLoc(
        latitude = 52.0 + metersNorth / METERS_PER_DEGREE,
        longitude = 5.0 + metersEast / (METERS_PER_DEGREE * cos(Math.toRadians(52.0))),
        accuracyMeters = accuracy,
        time = t0.plusSeconds(Math.round(minutes * 60)),
    )

    private fun still(startMinute: Int, count: Int, metersNorth: Double = 0.0) = (0 until count).map { loc(metersNorth, (startMinute + it).toDouble()) }

    private fun segment(locs: List<Loc>) = segmentTrack(locs, testDetection)

    /** For the tests with a stop of 3 or 4 locs whose subject is something else. */
    private val shortStops = testDetection.copy(minStopLocs = 3)

    /** "S5 M10 L" and so on: each segment's kind and loc count. */
    private fun List<TrackSegment>.shape() = joinToString(" ") {
        when (it) {
            is TrackSegment.Stop -> "S${it.locs.size}"
            is TrackSegment.Move -> "M${it.locs.size}"
            is TrackSegment.Lone -> "L"
        }
    }

    @Test
    fun noLocsGiveNoSegments() {
        assertTrue(segment(emptyList()).isEmpty())
    }

    @Test
    fun aStopWithNoiseIsOneStop() {
        val random = Random(1)
        val locs = (0 until 20).map { loc(random.nextGaussian() * 10, it.toDouble(), 15f, random.nextGaussian() * 10) }

        assertEquals("S20", segment(locs).shape())
    }

    @Test
    fun aNoiseFreeStrollIsOneMoveAndAStillPhoneOneStop() {
        for (accuracy in listOf(5f, 15f, 40f)) {
            for (count in listOf(10, 20)) {
                val stroll = (0 until count).map { loc(40.0 * it, it.toDouble(), accuracy) }
                val still = (0 until count).map { loc(0.0, it.toDouble(), accuracy) }

                assertEquals("$count ±$accuracy", "M$count", segment(stroll).shape())
                assertEquals("$count ±$accuracy", "S$count", segment(still).shape())
            }
        }
    }

    @Test
    fun aStrollToTheNorthEastHasItsVelocityInMetresPerMinute() {
        val move = segment((0 until 20).map { loc(30.0 * it, it.toDouble(), 5f, 20.0 * it) }).single() as TrackSegment.Move

        assertEquals(20.0, move.eastMetersPerMinute, 0.2)
        assertEquals(30.0, move.northMetersPerMinute, 0.2)
    }

    @Test
    fun aStrollAfterAStopIsAStopAndAMove() {
        val locs = still(0, 10) + (1..10).map { loc(80.0 * it, 9.0 + it) }

        assertEquals("S10 M10", segment(locs).shape())
    }

    @Test
    fun locsAreSortedByTimeAndSegmentsOrderedByStart() {
        val locs = still(0, 5) + still(30, 5, 500.0)

        val segments = segment(locs.reversed())

        assertEquals("S5 S5", segments.shape())
        assertEquals(listOf(t0, t0.plusSeconds(30 * 60)), segments.map { it.locs.first().time })
    }

    @Test
    fun aGapOfMoreThanTheMaximumCutsTwoBlocks() {
        assertEquals("S5 S5", segment(still(0, 5) + still(10, 5)).shape())
        assertEquals("S10", segment(still(0, 5) + still(9, 5)).shape()) // exactly 5 minutes apart: one block
    }

    @Test
    fun locsThatAreNotFittedDoNotFillAGap() {
        val inGap = listOf(loc(0.0, 6.0, accuracy = null), loc(0.0, 8.0, accuracy = 300f))

        assertEquals("S5 L L S5", segment(still(0, 5) + inGap + still(10, 5)).shape())
    }

    @Test
    fun locsWithoutUsableAccuracyAreLoneAndDoNotSplitASegment() {
        val unusable = listOf(loc(0.0, 1.5, accuracy = null), loc(0.0, 2.5, accuracy = 0f), loc(0.0, 3.5, accuracy = 100.5f))

        assertEquals("S6 L L L", segment(still(0, 6) + unusable).shape())
    }

    @Test
    fun anAccuracyOfExactlyTheMaximumIsFitted() {
        assertEquals("S5", segment(still(0, 4) + loc(0.0, 4.0, accuracy = 100f)).shape())
    }

    @Test
    fun theSecondOfTwoLocsAtOneTimeIsLoneInTheInputOrder() {
        val first = loc(0.0, 2.0, accuracy = 7f)
        val second = loc(0.0, 2.0, accuracy = 9f)

        val segments = segmentTrack(listOf(loc(0.0, 0.0), loc(0.0, 1.0), first, second, loc(0.0, 3.0)), shortStops)

        assertEquals("S4 L", segments.shape())
        assertEquals(second, (segments[1] as TrackSegment.Lone).loc)
    }

    @Test
    fun anUnusableLocAtTheTimeOfAUsableOneLeavesTheUsableOneFitted() {
        val segments = segmentTrack(listOf(loc(0.0, 0.0, accuracy = null)) + still(0, 3), shortStops)

        assertEquals("S3 L", segments.shape())
    }

    @Test
    fun aBlockOfFewerThanThreeFittedLocsIsLoneLocs() {
        assertEquals("L L S5 L", segment(still(0, 2) + still(10, 5) + still(30, 1)).shape())
    }

    @Test
    fun theCancellationCheckRunsInTheDynamicProgram() {
        val checks = AtomicInteger()

        segmentTrack(still(0, 10), testDetection) { checks.incrementAndGet() }

        // One per end of at least 3 locs per rho (forward), one per start of one (backward) and one per loc (the segments within the runs).
        assertEquals(RHO_GRID.size * 8 + 8 + 10, checks.get())
    }

    @Test(expected = CancellationException::class)
    fun aCancellationCheckThatThrowsAbandonsTheSegmentation() {
        segmentTrack(still(0, 200), testDetection) { throw CancellationException() }
    }

    @Test
    fun theMinimumStopLocsSettingIsUsed() {
        assertEquals("M4", segment(still(0, 4)).shape())
        assertEquals("S4", segmentTrack(still(0, 4), testDetection.copy(minStopLocs = 4)).shape())
    }

    @Test
    fun aHigherWalkingSpeedSettingIsUsed() {
        val drift = (0 until 10).map { loc(4.75 * it, it.toDouble(), 15f) }

        assertEquals("M10", segmentTrack(drift, testDetection).shape())
        // A position prior this narrow and a velocity prior this wide make the same drift a Stop.
        assertEquals("S10", segmentTrack(drift, testDetection.copy(walkingSpeedMetersPerMinute = 200, positionReachMinutes = 120)).shape())
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.08
    }
}
