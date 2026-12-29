package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * [mergeStationaryPeriods]: segmentation, then bridging, as track points. The expectations are those of `scripts/segmentation/bridge.py`
 * on the same input.
 */
@Category(TestKind.Logic::class)
class StationaryPeriodsTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    /** A loc [metersNorth] of the origin (52.0, 5.0); one degree of latitude is about 111 195 m. */
    private fun locAt(metersNorth: Double, minutes: Long = 0, seconds: Long = 0, accuracy: Float? = 5f): Loc =
        aLoc(latitude = 52.0 + metersNorth / METERS_PER_DEGREE, accuracyMeters = accuracy, time = t0.plusSeconds(minutes * 60 + seconds))

    /** [count] locs at [metersNorth], a minute apart from [startMinute] on. */
    private fun still(metersNorth: Double, startMinute: Long, count: Int) = (0 until count).map { locAt(metersNorth, minutes = startMinute + it) }

    private fun merge(locs: List<Loc>) = mergeStationaryPeriods(locs, testDetection)

    /** For the tests with a stop of 3 or 4 locs, whose subject is something else (weighting, outliers, order). */
    private val shortStops = testDetection.copy(minStopLocs = 3)

    private fun mergeShort(locs: List<Loc>) = mergeStationaryPeriods(locs, shortStops)

    private fun north(meters: Double) = 52.0 + meters / METERS_PER_DEGREE

    private fun stationary(points: List<TrackPoint>) = points.single() as TrackPoint.Stationary

    private fun singles(points: List<TrackPoint>) = points.map { (it as TrackPoint.Single).loc }

    @Test
    fun noLocsGiveNoPoints() {
        assertTrue(merge(emptyList()).isEmpty())
    }

    @Test
    fun oneLocStaysASingleLoc() {
        val loc = locAt(0.0)

        assertEquals(listOf<TrackPoint>(TrackPoint.Single(loc)), merge(listOf(loc)))
    }

    @Test
    fun twoCloseLocsAreTooFewForAStop() {
        val locs = listOf(locAt(0.0, minutes = 0, accuracy = 4f), locAt(5.0, minutes = 1, accuracy = 8f))

        assertEquals(locs, singles(merge(locs)))
    }

    @Test
    fun threeLocsMergeIntoOneStationaryPointAtTheWeightedMeanWithTheFirstTime() {
        // Accuracies 4, 8 and 8 m weigh 4 : 1 : 1, so the mean lies (5 + 5) / 6 = 1.667 m from the first loc.
        val point = stationary(
            mergeShort(listOf(locAt(0.0, minutes = 0, accuracy = 4f), locAt(5.0, minutes = 1, accuracy = 8f), locAt(5.0, minutes = 2, accuracy = 8f))),
        )

        assertEquals(north(5.0 / 3), point.latitude, 1e-7)
        assertEquals(5.0, point.longitude, 1e-9)
        assertEquals(t0, point.time)
        assertEquals(t0.plusSeconds(120), point.endTime)
        assertEquals(3, point.locCount)
    }

    @Test
    fun theAccuracyOfAPeriodIsItsCombinedAccuracyNotTheSmallestOfItsLocs() {
        val point = stationary(
            mergeShort(listOf(locAt(0.0, minutes = 0, accuracy = 8f), locAt(0.0, minutes = 1, accuracy = 3f), locAt(0.0, minutes = 2, accuracy = 6f))),
        )

        // n_eff = 1 + 2 tanh(0.1) = 1.199; 1/(1/64 + 1/9 + 1/36) = 6.472 m² × 3 / 1.199 = 16.19; the root is 4.024 m, not 3 m.
        assertEquals(4.024f, point.accuracyMeters, 0.005f)
    }

    @Test
    fun walkingAtOneLocPerMinuteMergesNothing() {
        // 84 m per minute with 20 m accuracy.
        val walk = (0..9).map { locAt(84.0 * it, minutes = it.toLong(), accuracy = 20f) }

        assertEquals(walk, singles(merge(walk)))
    }

    @Test
    fun theLocsOfAMoveCarryItsTimeSpanAndVelocity() {
        val walk = (0..9).map { locAt(84.0 * it, minutes = it.toLong(), accuracy = 20f) }

        val moves = merge(walk).map { (it as TrackPoint.Single).move }.toSet()

        val move = checkNotNull(moves.single())
        assertEquals(t0, move.startTime)
        assertEquals(t0.plusSeconds(9 * 60), move.endTime)
        assertEquals(84.0, move.northMetersPerMinute, 0.5)
        assertEquals(0.0, move.eastMetersPerMinute, 0.5)
    }

    @Test
    fun unsortedInputIsSortedByTimeFirst() {
        val locs = still(0.0, 0, 3) + still(500.0, 40, 1)

        val points = mergeShort(locs.reversed())

        assertEquals(listOf(t0, t0.plusSeconds(40 * 60)), points.map { it.time })
        assertEquals(t0.plusSeconds(120), (points[0] as TrackPoint.Stationary).endTime)
    }

    @Test
    fun theSecondOfTwoLocsAtOneTimeStandsAloneAfterTheStop() {
        val points = mergeShort(still(0.0, 0, 3) + locAt(0.0, minutes = 0))

        assertEquals(listOf(true, false), points.map { it is TrackPoint.Stationary })
    }

    @Test
    fun theResultStaysInTimeOrderAcrossStationaryAndSinglePoints() {
        val locs = still(0.0, 0, 3) + still(300.0, 40, 1) + still(600.0, 80, 3)

        val points = mergeShort(locs)

        assertEquals(listOf(0L, 40 * 60L, 80 * 60L), points.map { it.time.epochSecond - t0.epochSecond })
        assertEquals(listOf(true, false, true), points.map { it is TrackPoint.Stationary })
    }

    @Test
    fun aLongerMaxGapKeepsLocsThatCameLaterThanTheDefaultAllowsInOneBlock() {
        val locs = still(0.0, 0, 2) + still(0.0, 8, 2)

        assertEquals(4, mergeShort(locs).size)
        assertEquals(4, stationary(mergeStationaryPeriods(locs, shortStops.copy(maxGap = Duration.ofMinutes(10)))).locCount)
    }

    @Test
    fun aHigherMaxJoinAccuracyLetsAVagueLocBeFitted() {
        val locs = still(0.0, 0, 2) + locAt(0.0, minutes = 2, accuracy = 120f)

        assertEquals(3, mergeShort(locs).size)
        assertEquals(3, stationary(mergeStationaryPeriods(locs, shortStops.copy(maxJoinAccuracyMeters = 150f))).locCount)
    }

    @Test
    fun eightLocsOneMinuteApartAtOneSpotMergeIntoOnePeriodOfEight() {
        assertEquals(8, stationary(merge(still(0.0, 0, 8))).locCount)
    }

    // All locs below have accuracy 5 m.

    @Test
    fun aModestExcursionIsPartOfTheStop() {
        val point = stationary(merge(still(0.0, 0, 3) + locAt(12.0, minutes = 3) + still(0.0, 4, 3)))

        assertEquals(7, point.locCount)
        assertEquals(0, point.outlierCount)
        assertEquals(north(12.0 / 7), point.latitude, 1e-7)
        assertEquals(3.955f, point.accuracyMeters, 0.005f)
        assertEquals(t0.plusSeconds(6 * 60), point.endTime)
    }

    @Test
    fun twoExcursionsAreBothPartOfTheStop() {
        val locs = still(0.0, 0, 3) + locAt(12.0, minutes = 3) + still(0.0, 4, 3) + locAt(-12.0, minutes = 7) + still(0.0, 8, 3)

        val point = stationary(merge(locs))

        assertEquals(11, point.locCount)
        assertEquals(0, point.outlierCount)
    }

    @Test
    fun aStrayLocAmongFourIsPartOfTheStop() {
        val point = stationary(mergeShort(still(0.0, 0, 2) + locAt(12.6, minutes = 2) + still(0.0, 3, 1)))

        assertEquals(4, point.locCount)
        assertEquals(0, point.outlierCount)
    }

    @Test
    fun aMoveThatStaysAtTheSpotIsBridgedAsOutliersAndLeftOutOfTheMean() {
        // A stop of 18, a Move of 6 around the stray loc at minute 20 and a stop of 16; the Move passes the outlier test.
        val locs = still(0.0, 0, 20) + locAt(12.6, minutes = 20) + still(0.0, 21, 19)

        assertTrue(segmentTrack(locs, testDetection).any { it is TrackSegment.Move })
        val point = stationary(merge(locs))

        assertEquals(40, point.locCount)
        assertEquals(6, point.outlierCount)
        assertEquals(north(0.0), point.latitude, 1e-9)
    }

    @Test
    fun periodsAtDifferentSpotsAreNeverBridged() {
        val locs = still(0.0, 0, 3) + locAt(12.0, minutes = 3) + still(100.0, 4, 3)

        assertEquals(listOf(4, 3), mergeShort(locs).map { (it as TrackPoint.Stationary).locCount })
    }

    @Test
    fun aLocWithoutAccuracyWithinAStopIsListedAfterItAndNotCountedInIt() {
        val noAccuracy = locAt(12.5, minutes = 2, seconds = 30, accuracy = null)

        val points = mergeShort(still(0.0, 0, 2) + noAccuracy + still(0.0, 3, 2))

        assertEquals(4, (points[0] as TrackPoint.Stationary).locCount)
        assertEquals(TrackPoint.Single(noAccuracy), points[1])
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}
