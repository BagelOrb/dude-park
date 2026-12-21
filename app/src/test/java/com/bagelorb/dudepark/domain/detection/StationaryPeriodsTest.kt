package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationaryPeriodsTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    /** A fix [metersNorth] of the origin (52.0, 5.0); one degree of latitude is about 111 195 m. */
    private fun fixAt(metersNorth: Double, minutes: Long = 0, seconds: Long = 0, accuracy: Float? = 5f): LocationFix =
        aFix(latitude = 52.0 + metersNorth / METERS_PER_DEGREE, accuracyMeters = accuracy, time = t0.plusSeconds(minutes * 60 + seconds))

    private fun merge(fixes: List<LocationFix>) = mergeStationaryPeriods(fixes, testDetection)

    private fun north(meters: Double) = 52.0 + meters / METERS_PER_DEGREE

    private fun singles(points: List<TrackPoint>) = points.map { (it as TrackPoint.Single).fix }

    @Test
    fun noFixesGiveNoPoints() {
        assertTrue(merge(emptyList()).isEmpty())
    }

    @Test
    fun oneFixStaysASingleFix() {
        val fix = fixAt(0.0)

        assertEquals(listOf<TrackPoint>(TrackPoint.Single(fix)), merge(listOf(fix)))
    }

    @Test
    fun twoCloseFixesMergeIntoOneStationaryPointAtTheWeightedMeanWithTheFirstTime() {
        // Accuracies 4 and 8 m weigh 1/16 : 1/64 = 4 : 1, so the mean lies 5 m × 1/5 = 1 m from the first fix.
        val first = fixAt(0.0, minutes = 0, accuracy = 4f)
        val second = fixAt(5.0, minutes = 1, accuracy = 8f)

        val point = merge(listOf(first, second)).single() as TrackPoint.Stationary

        assertEquals(north(1.0), point.latitude, 1e-7)
        assertEquals(5.0, point.longitude, 1e-9)
        assertEquals(t0, point.time)
        assertEquals(t0.plusSeconds(60), point.endTime)
        assertEquals(2, point.fixCount)
    }

    @Test
    fun theAccuracyOfAPeriodIsTheSmallestAccuracyAmongItsFixes() {
        val point = merge(
            listOf(fixAt(0.0, minutes = 0, accuracy = 8f), fixAt(0.0, minutes = 1, accuracy = 3f), fixAt(0.0, minutes = 2, accuracy = 6f)),
        ).single() as TrackPoint.Stationary

        assertEquals(3f, point.accuracyMeters)
    }

    // Two fixes of 5 m accuracy: sigma = 5 / 1.5096 = 3.312 m each, so the limit at alpha = 5 % is sqrt(5.991 × 2 × 3.312²) = 11.46 m.
    @Test
    fun aFixJustInsideTheSignificanceDistanceFromThePeriodJoinsIt() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(11.3, minutes = 1)))

        assertEquals(1, points.size)
    }

    @Test
    fun aFixJustOutsideTheSignificanceDistanceEndsThePeriodAndStandsAlone() {
        val first = fixAt(0.0, minutes = 0)
        val second = fixAt(11.6, minutes = 1)

        assertEquals(listOf(first, second), singles(merge(listOf(first, second))))
    }

    // alpha = 1 %: sqrt(9.210 × 21.94) = 14.2 m; alpha = 10 %: sqrt(4.605 × 21.94) = 10.05 m.
    @Test
    fun aSmallerSignificanceLevelJoinsMoreThanALargerOne() {
        val fixes = listOf(fixAt(0.0, minutes = 0), fixAt(12.0, minutes = 1))

        assertEquals(1, mergeStationaryPeriods(fixes, testDetection.copy(significance = 0.01)).size)
        assertEquals(2, mergeStationaryPeriods(fixes, testDetection.copy(significance = 0.10)).size)
    }

    @Test
    fun thePeriodSigmaIsTheSmallestSigmaNotOneShrunkWithTheFixCount() {
        // Four fixes at one place: a sigma shrunk by sqrt(4) would allow only 9.1 m; the smallest sigma allows 11.46 m.
        val still = (0L until 4L).map { fixAt(0.0, minutes = it) }

        val points = merge(still + fixAt(11.3, minutes = 4))

        assertEquals(5, (points.single() as TrackPoint.Stationary).fixCount)
    }

    @Test
    fun aFixAtTheEdgeOfAGrowingPeriodIsMeasuredFromTheRunningMean() {
        // Two fixes at 0 and 12 m (accuracy 10 m each, equal weights) put the mean at 6 m; a third at 24 m is 18 m away: inside the 22.9 m limit.
        val points = merge(
            listOf(fixAt(0.0, minutes = 0, accuracy = 10f), fixAt(12.0, minutes = 1, accuracy = 10f), fixAt(24.0, minutes = 2, accuracy = 10f)),
        )

        assertEquals(3, (points.single() as TrackPoint.Stationary).fixCount)
    }

    @Test
    fun aGapOfMoreThanFiveMinutesEndsThePeriod() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 5, seconds = 1)))

        assertEquals(2, points.size)
    }

    @Test
    fun aGapOfExactlyFiveMinutesStillJoins() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 5)))

        assertEquals(1, points.size)
    }

    @Test
    fun aFixWithoutAccuracySplitsThePeriodAndStandsAlone() {
        val noAccuracy = fixAt(0.0, minutes = 1, accuracy = null)
        val points = merge(listOf(fixAt(0.0, minutes = 0), noAccuracy, fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
        assertEquals(TrackPoint.Single(noAccuracy), points[1])
    }

    @Test
    fun aFixWithAccuracyZeroSplitsThePeriod() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 0f), fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
    }

    @Test
    fun aFixWithAccuracyAbove100MetresSplitsThePeriod() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 100.5f), fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
    }

    @Test
    fun aFixWithAccuracyOf100MetresStillJoins() {
        val points = merge(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 100f)))

        assertEquals(1, points.size)
    }

    @Test
    fun walkingAtOneFixPerMinuteMergesNothing() {
        // 1.4 m/s is 84 m per minute; with 20 m accuracy the limit is 45.9 m.
        val walk = (0..9).map { fixAt(84.0 * it, minutes = it.toLong(), accuracy = 20f) }

        assertEquals(walk, singles(merge(walk)))
    }

    @Test
    fun unsortedInputIsSortedByTimeFirst() {
        val first = fixAt(0.0, minutes = 0)
        val second = fixAt(0.0, minutes = 1)
        val far = fixAt(500.0, minutes = 2)

        val points = merge(listOf(far, second, first))

        assertEquals(listOf(t0, t0.plusSeconds(120)), points.map { it.time })
        assertEquals(t0.plusSeconds(60), (points[0] as TrackPoint.Stationary).endTime)
    }

    @Test
    fun fixesWithEqualTimesAtOnePlaceMerge() {
        val point = merge(listOf(fixAt(0.0), fixAt(0.0))).single() as TrackPoint.Stationary

        assertEquals(t0, point.time)
        assertEquals(t0, point.endTime)
        assertEquals(2, point.fixCount)
    }

    @Test
    fun theResultStaysInTimeOrderAcrossStationaryAndSinglePoints() {
        val fixes = listOf(
            fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1), // period
            fixAt(300.0, minutes = 2), // alone
            fixAt(600.0, minutes = 3), fixAt(600.0, minutes = 4), // period
        )

        val points = merge(fixes)

        assertEquals(listOf(0L, 120L, 180L), points.map { it.time.epochSecond - t0.epochSecond })
        assertEquals(listOf(true, false, true), points.map { it is TrackPoint.Stationary })
    }

    @Test
    fun aLongerMaxGapJoinsAFixThatCameLaterThanTheDefaultAllows() {
        val fixes = listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 8))

        assertEquals(2, mergeStationaryPeriods(fixes, testDetection).size)
        assertEquals(1, mergeStationaryPeriods(fixes, testDetection.copy(maxGap = Duration.ofMinutes(10))).size)
    }

    @Test
    fun aHigherMaxJoinAccuracyLetsAVagueFixJoinAPeriod() {
        val fixes = listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 120f))

        assertEquals(2, mergeStationaryPeriods(fixes, testDetection).size)
        assertEquals(1, mergeStationaryPeriods(fixes, testDetection.copy(maxJoinAccuracyMeters = 150f)).size)
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }

    @Test
    fun eightFixesOneMinuteApartAtOneSpotMergeIntoOnePeriodOfEight() {
        // The gap is measured from the period's last fix: measured from its first fix, the 6th fix (5+ min later) would start a new period.
        val fixes = (0L until 8L).map { fixAt(0.0, minutes = it) }

        val point = merge(fixes).single() as TrackPoint.Stationary

        assertEquals(8, point.fixCount)
    }

    // Bridging one outlier. All fixes have accuracy 5 m (sigma 3.312 m): joining needs <= 11.46 m, and z = distance / 4.684 m for an outlier.

    /** [count] fixes at [metersNorth], a minute apart from [startMinute] on. */
    private fun still(metersNorth: Double, startMinute: Long, count: Int) = (0 until count).map { fixAt(metersNorth, minutes = startMinute + it) }

    private fun stationary(points: List<TrackPoint>) = points.single() as TrackPoint.Stationary

    @Test
    fun aModestOutlierBetweenTwoPeriodsAtOneSpotIsBridged() {
        // 12.5 m is z = 2.67: too far to join on its own (limit z 2.45), but plausible among 7 fixes (p_any = 22 %).
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + still(0.0, 4, 3)

        val point = stationary(merge(fixes))

        assertEquals(7, point.fixCount)
        assertEquals(1, point.outlierCount)
    }

    @Test
    fun theBridgedPeriodIsBridgedAgainWithAFollowingPeriod() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + still(0.0, 4, 3) + fixAt(-12.5, minutes = 7) + still(0.0, 8, 3)

        val point = stationary(merge(fixes))

        assertEquals(11, point.fixCount)
        assertEquals(2, point.outlierCount)
    }

    @Test
    fun anOutlierAt3Point2SigmaIsNotBridgedWithFourFixesButIsWithForty() {
        // d = 15.0 m is z = 3.20: p_any = 1 - (1 - exp(-5.12))^N = 2.4 % for N = 4, 21 % for N = 40.
        val few = still(0.0, 0, 2) + fixAt(15.0, minutes = 2) + still(0.0, 3, 1)
        val many = still(0.0, 0, 20) + fixAt(15.0, minutes = 20) + still(0.0, 21, 19)

        assertEquals(3, merge(few).size)
        assertEquals(40, stationary(merge(many)).fixCount)
    }

    @Test
    fun periodsAtDifferentSpotsAreNeverBridged() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + still(100.0, 4, 3)

        assertEquals(listOf(true, false, true), merge(fixes).map { it is TrackPoint.Stationary })
    }

    @Test
    fun aGapOfMoreThanFiveMinutesBeforeTheOutlierBlocksTheBridge() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 8) + still(0.0, 9, 3)

        assertEquals(3, merge(fixes).size)
    }

    @Test
    fun aGapOfMoreThanFiveMinutesAfterTheOutlierBlocksTheBridge() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + still(0.0, 9, 3)

        assertEquals(3, merge(fixes).size)
    }

    @Test
    fun twoConsecutiveOutliersAreNotBridged() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + fixAt(25.0, minutes = 4) + still(0.0, 5, 3)

        assertEquals(listOf(true, false, false, true), merge(fixes).map { it is TrackPoint.Stationary })
    }

    @Test
    fun anOutlierWithoutAccuracyIsNotBridged() {
        val fixes = still(0.0, 0, 2) + fixAt(12.5, minutes = 2, accuracy = null) + still(0.0, 3, 2)

        assertEquals(3, merge(fixes).size)
    }

    @Test
    fun theOutlierIsLeftOutOfTheMeanButCountedWithItsTimes() {
        val fixes = still(0.0, 0, 3) + fixAt(12.5, minutes = 3) + still(0.0, 4, 3)

        val point = stationary(merge(fixes))

        assertEquals(north(0.0), point.latitude, 1e-9)
        assertEquals(5f, point.accuracyMeters)
        assertEquals(t0, point.time)
        assertEquals(t0.plusSeconds(6 * 60), point.endTime)
    }
}
