package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationaryPeriodsTest {
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    /** A fix [metersNorth] of the origin (52.0, 5.0); one degree of latitude is about 111 195 m. */
    private fun fixAt(metersNorth: Double, minutes: Long = 0, seconds: Long = 0, accuracy: Float? = 5f): LocationFix =
        aFix(latitude = 52.0 + metersNorth / METERS_PER_DEGREE, accuracyMeters = accuracy, time = t0.plusSeconds(minutes * 60 + seconds))

    private fun north(meters: Double) = 52.0 + meters / METERS_PER_DEGREE

    private fun singles(points: List<TrackPoint>) = points.map { (it as TrackPoint.Single).fix }

    @Test
    fun noFixesGiveNoPoints() {
        assertTrue(mergeStationaryPeriods(emptyList()).isEmpty())
    }

    @Test
    fun oneFixStaysASingleFix() {
        val fix = fixAt(0.0)

        assertEquals(listOf<TrackPoint>(TrackPoint.Single(fix)), mergeStationaryPeriods(listOf(fix)))
    }

    @Test
    fun twoCloseFixesMergeIntoOneStationaryPointAtTheWeightedMeanWithTheFirstTime() {
        // Accuracies 4 and 8 m weigh 1/16 : 1/64 = 4 : 1, so the mean lies 5 m × 1/5 = 1 m from the first fix.
        val first = fixAt(0.0, minutes = 0, accuracy = 4f)
        val second = fixAt(5.0, minutes = 1, accuracy = 8f)

        val point = mergeStationaryPeriods(listOf(first, second)).single() as TrackPoint.Stationary

        assertEquals(north(1.0), point.latitude, 1e-7)
        assertEquals(5.0, point.longitude, 1e-9)
        assertEquals(t0, point.time)
        assertEquals(t0.plusSeconds(60), point.endTime)
        assertEquals(2, point.fixCount)
    }

    @Test
    fun theAccuracyOfAPeriodIsTheSmallestAccuracyAmongItsFixes() {
        val point = mergeStationaryPeriods(
            listOf(fixAt(0.0, minutes = 0, accuracy = 8f), fixAt(0.0, minutes = 1, accuracy = 3f), fixAt(0.0, minutes = 2, accuracy = 6f)),
        ).single() as TrackPoint.Stationary

        assertEquals(3f, point.accuracyMeters)
    }

    @Test
    fun aFixJustInsideTwiceItsAccuracyFromThePeriodJoinsIt() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(9.0, minutes = 1)))

        assertEquals(1, points.size)
    }

    @Test
    fun aFixOutsideTwiceItsAccuracyEndsThePeriodAndStandsAlone() {
        val first = fixAt(0.0, minutes = 0)
        val second = fixAt(11.0, minutes = 1)

        assertEquals(listOf(first, second), singles(mergeStationaryPeriods(listOf(first, second))))
    }

    @Test
    fun aFixAtTheEdgeOfAGrowingPeriodIsMeasuredFromTheRunningMean() {
        // Two fixes at 0 and 12 m (accuracy 10 m each, equal weights) put the mean at 6 m; a third at 24 m is 18 m away: inside 2 × 10.
        val points = mergeStationaryPeriods(
            listOf(fixAt(0.0, minutes = 0, accuracy = 10f), fixAt(12.0, minutes = 1, accuracy = 10f), fixAt(24.0, minutes = 2, accuracy = 10f)),
        )

        assertEquals(3, (points.single() as TrackPoint.Stationary).fixCount)
    }

    @Test
    fun aGapOfMoreThanFiveMinutesEndsThePeriod() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 5, seconds = 1)))

        assertEquals(2, points.size)
    }

    @Test
    fun aGapOfExactlyFiveMinutesStillJoins() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 5)))

        assertEquals(1, points.size)
    }

    @Test
    fun aFixWithoutAccuracySplitsThePeriodAndStandsAlone() {
        val noAccuracy = fixAt(0.0, minutes = 1, accuracy = null)
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), noAccuracy, fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
        assertEquals(TrackPoint.Single(noAccuracy), points[1])
    }

    @Test
    fun aFixWithAccuracyZeroSplitsThePeriod() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 0f), fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
    }

    @Test
    fun aFixWithAccuracyAbove100MetresSplitsThePeriod() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 100.5f), fixAt(0.0, minutes = 2)))

        assertEquals(3, points.size)
    }

    @Test
    fun aFixWithAccuracyOf100MetresStillJoins() {
        val points = mergeStationaryPeriods(listOf(fixAt(0.0, minutes = 0), fixAt(0.0, minutes = 1, accuracy = 100f)))

        assertEquals(1, points.size)
    }

    @Test
    fun walkingAtOneFixPerMinuteMergesNothing() {
        // 1.4 m/s is 84 m per minute; with 20 m accuracy the gate is 40 m.
        val walk = (0..9).map { fixAt(84.0 * it, minutes = it.toLong(), accuracy = 20f) }

        assertEquals(walk, singles(mergeStationaryPeriods(walk)))
    }

    @Test
    fun unsortedInputIsSortedByTimeFirst() {
        val first = fixAt(0.0, minutes = 0)
        val second = fixAt(0.0, minutes = 1)
        val far = fixAt(500.0, minutes = 2)

        val points = mergeStationaryPeriods(listOf(far, second, first))

        assertEquals(listOf(t0, t0.plusSeconds(120)), points.map { it.time })
        assertEquals(t0.plusSeconds(60), (points[0] as TrackPoint.Stationary).endTime)
    }

    @Test
    fun fixesWithEqualTimesAtOnePlaceMerge() {
        val point = mergeStationaryPeriods(listOf(fixAt(0.0), fixAt(0.0))).single() as TrackPoint.Stationary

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

        val points = mergeStationaryPeriods(fixes)

        assertEquals(listOf(0L, 120L, 180L), points.map { it.time.epochSecond - t0.epochSecond })
        assertEquals(listOf(true, false, true), points.map { it is TrackPoint.Stationary })
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }

    @Test
    fun eightFixesOneMinuteApartAtOneSpotMergeIntoOnePeriodOfEight() {
        // The gap is measured from the period's last fix: measured from its first fix, the 6th fix (5+ min later) would start a new period.
        val fixes = (0L until 8L).map { fixAt(0.0, minutes = it) }

        val point = mergeStationaryPeriods(fixes).single() as TrackPoint.Stationary

        assertEquals(8, point.fixCount)
    }
}
