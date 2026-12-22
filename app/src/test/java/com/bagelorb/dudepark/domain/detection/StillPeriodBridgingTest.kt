package com.bagelorb.dudepark.domain.detection

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LocationFix
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testDetection
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bridging of docs/specs/still-period-gaps.md, through `mergeStationaryPeriods` and, for the reusable part, `bridgePeriods`. */
class StillPeriodBridgingTest {
    private val t0 = Instant.parse("2026-01-01T17:00:00Z")

    private fun fixAt(metersNorth: Double, minutes: Double, accuracy: Float? = 5f) =
        aFix(latitude = 52.0 + metersNorth / METERS_PER_DEGREE, accuracyMeters = accuracy, time = t0.plusSeconds(Math.round(minutes * 60)))

    /** [count] fixes of [accuracy] at [metersNorth], evenly spread from [startMinute] to [endMinute]. */
    private fun still(metersNorth: Double, startMinute: Double, endMinute: Double, count: Int, accuracy: Float = 5f) =
        (0 until count).map { fixAt(metersNorth, startMinute + (endMinute - startMinute) * it / (count - 1), accuracy) }

    private fun merge(fixes: List<LocationFix>, estimates: List<ActivityEstimate> = emptyList(), limit: Float? = null) =
        mergeStationaryPeriods(fixes, testDetection, limit, estimates)

    private fun estimate(minute: Double, type: ActivityType, confidence: Int) =
        ActivityEstimate(t0.plusSeconds(Math.round(minute * 60)), mapOf(type to confidence))

    /** The two stops of the phone: 17 fixes of ±12 m (17:28–17:46) and 7 of ±16 m (18:04–18:10), at one spot. */
    private fun phoneStops(gapEndMinute: Double = 64.0) =
        still(0.0, 28.0, 46.0, 17, accuracy = 12f) + still(0.0, gapEndMinute, gapEndMinute + 6, 7, accuracy = 16f)

    @Test
    fun theTwoStopsFromThePhoneMergeIntoOneOf24Fixes() {
        val point = merge(phoneStops()).single() as TrackPoint.Stationary

        assertEquals(24, point.fixCount)
        assertEquals(0, point.outlierCount)
        assertEquals(t0.plusSeconds(28 * 60), point.time)
        assertEquals(t0.plusSeconds(70 * 60), point.endTime)
    }

    @Test
    fun theMergedStopIsMoreAccurateThanEitherPart() {
        val point = merge(phoneStops()).single() as TrackPoint.Stationary

        // The first stop alone is 7.2 m; adding the second stop's fixes and another independent sample can only improve it.
        assertTrue(point.accuracyMeters < 7.1f)
    }

    @Test
    fun aGapOf31MinutesIsNotBridged() {
        assertEquals(2, merge(phoneStops(gapEndMinute = 46.0 + 31)).size)
    }

    @Test
    fun aGapOf29MinutesIsBridged() {
        assertEquals(1, merge(phoneStops(gapEndMinute = 46.0 + 29)).size)
    }

    @Test
    fun aMaxBridgeGapSettingChangesTheLimit() {
        val fixes = phoneStops()

        assertEquals(2, mergeStationaryPeriods(fixes, testDetection.copy(maxBridgeGap = Duration.ofMinutes(10))).size)
    }

    @Test
    fun aVehicleEstimateOf80PercentInTheGapBlocksTheMerge() {
        val points = merge(phoneStops(), listOf(estimate(55.0, ActivityType.IN_VEHICLE, 80)))

        assertEquals(2, points.size)
    }

    @Test
    fun aStillEstimateOf100PercentInTheGapAllowsTheMerge() {
        val points = merge(phoneStops(), listOf(estimate(55.0, ActivityType.STILL, 100)))

        assertEquals(1, points.size)
    }

    @Test
    fun aMovingEstimateBelowTheConfidenceDoesNotBlock() {
        assertEquals(1, merge(phoneStops(), listOf(estimate(55.0, ActivityType.WALKING, 49))).size)
    }

    @Test
    fun aMovingEstimateOutsideTheGapDoesNotBlock() {
        val before = estimate(40.0, ActivityType.IN_VEHICLE, 90)
        val after = estimate(65.0, ActivityType.IN_VEHICLE, 90)

        assertEquals(1, merge(phoneStops(), listOf(before, after)).size)
    }

    @Test
    fun aHiddenInaccurateFixNearTheSpotAllowsTheMerge() {
        // 100 m away with accuracy 200 m (σ 132 m): z² = 0.57, an ordinary fix. It is hidden by the 50 m limit and stays invisible.
        val fixes = phoneStops() + fixAt(100.0, 55.0, accuracy = 200f)

        val points = merge(fixes, limit = 50f)

        assertEquals(24, (points.single() as TrackPoint.Stationary).fixCount)
    }

    @Test
    fun aHiddenFixTwoKilometresAwayBlocksTheMerge() {
        val fixes = phoneStops() + fixAt(2000.0, 55.0, accuracy = 200f)

        assertEquals(2, merge(fixes, limit = 50f).size)
    }

    @Test
    fun aFarInaccurateFixBlocksEvenWhenNothingIsHidden() {
        val fixes = phoneStops() + fixAt(2000.0, 55.0, accuracy = 80f)

        // With the filter off, the 80 m fix is visible: a stand-alone fix 2 km away between the stops blocks the merge.
        assertEquals(3, merge(fixes).size)
    }

    @Test
    fun aHiddenFixWithoutAccuracyCarriesNoEvidence() {
        val fixes = phoneStops() + fixAt(2000.0, 55.0, accuracy = null)

        assertEquals(1, merge(fixes, limit = 50f).size)
    }

    @Test
    fun twoSmallJumpsBetweenTwoStillStretchesArePartOfTheStop() {
        val fixes = still(0.0, 0.0, 4.0, 5) + fixAt(12.0, 6.0) + fixAt(-12.0, 8.0) + still(0.0, 10.0, 14.0, 5)

        val point = merge(fixes).single() as TrackPoint.Stationary

        assertEquals(12, point.fixCount)
        assertEquals(0, point.outlierCount)
        assertEquals(t0, point.time)
        assertEquals(t0.plusSeconds(14 * 60), point.endTime)
    }

    @Test
    fun stopsAtDifferentSpotsNeverMerge() {
        val fixes = still(0.0, 0.0, 4.0, 5) + still(100.0, 10.0, 14.0, 5)

        assertEquals(2, merge(fixes).size)
    }

    @Test
    fun aMergedStopBridgesAgainWithAFollowingStop() {
        val fixes = still(0.0, 0.0, 2.0, 3) + still(0.0, 10.0, 12.0, 3) + still(0.0, 25.0, 27.0, 3)

        val point = mergeStationaryPeriods(fixes, testDetection.copy(minStopLocs = 3)).single() as TrackPoint.Stationary

        assertEquals(9, point.fixCount)
    }

    @Test
    fun aLoneFixIsNeverTheFirstPartOfABridge() {
        val fixes = listOf(fixAt(0.0, 0.0)) + still(0.0, 10.0, 14.0, 5)

        assertEquals(2, merge(fixes).size)
    }

    @Test
    fun aStopFollowedAfterABlockGapByOneOrTwoLocsAtTheSameSpotDoesNotMergeWithThem() {
        val stop = still(0.0, 0.0, 4.0, 5)

        assertEquals(2, merge(stop + fixAt(0.0, 10.0)).size)
        assertEquals(3, merge(stop + fixAt(0.0, 10.0) + fixAt(0.0, 11.0)).size)
    }

    @Test
    fun walkingAtOneFixPerMinuteMergesNothing() {
        val walk = (0..29).map { fixAt(84.0 * it, it.toDouble(), accuracy = 20f) }

        assertEquals(30, merge(walk).size)
    }

    // The reusable part, as T18 will call it: periods and lone fixes in time order, plus the hidden fixes and the estimates.

    private fun periodOf(fixes: List<LocationFix>) = StillPeriod.of(fixes, testDetection.errorCorrelation)

    private fun bridge(items: List<BridgeItem>, hidden: List<LocationFix> = emptyList(), estimates: List<ActivityEstimate> = emptyList()) =
        bridgePeriods(items, hidden, estimates, testDetection)

    @Test
    fun twoPeriodsAtOneSpotAreBridgedIntoOne() {
        val a = periodOf(still(0.0, 0.0, 4.0, 5))
        val b = periodOf(still(0.0, 10.0, 14.0, 5))

        val result = bridge(listOf(BridgeItem.Period(a), BridgeItem.Period(b)))

        assertEquals(1, result.size)
        assertEquals(10, (result.single() as BridgeItem.Period).period.members.size)
    }

    @Test
    fun aMoveBetweenTwoStopsIsBridgedWhenItsFixesStayAtTheSpot() {
        // Stop–Move–Stop with the Move's fixes as lone fixes of the spot (a short wobble).
        val a = periodOf(still(0.0, 0.0, 4.0, 5))
        val b = periodOf(still(0.0, 10.0, 14.0, 5))
        val wobble = listOf(BridgeItem.Lone(fixAt(11.0, 6.0)), BridgeItem.Lone(fixAt(-11.0, 8.0)))

        val result = bridge(listOf(BridgeItem.Period(a)) + wobble + BridgeItem.Period(b))

        assertEquals(2, (result.single() as BridgeItem.Period).period.outliers.size)
    }

    @Test
    fun aMoveBetweenTwoStopsIsNotBridgedWhenItLeavesTheSpot() {
        val a = periodOf(still(0.0, 0.0, 4.0, 5))
        val b = periodOf(still(0.0, 10.0, 14.0, 5))
        val away = (1..3).map { BridgeItem.Lone(fixAt(300.0 * it, 4.0 + 2 * it)) }

        val result = bridge(listOf(BridgeItem.Period(a)) + away + BridgeItem.Period(b))

        assertEquals(5, result.size)
    }

    @Test
    fun hiddenFixesAndEstimatesAreEvidenceForBridgePeriods() {
        val a = BridgeItem.Period(periodOf(still(0.0, 0.0, 4.0, 5)))
        val b = BridgeItem.Period(periodOf(still(0.0, 10.0, 14.0, 5)))

        assertEquals(2, bridge(listOf(a, b), hidden = listOf(fixAt(2000.0, 7.0, accuracy = 200f))).size)
        assertEquals(2, bridge(listOf(a, b), estimates = listOf(estimate(7.0, ActivityType.ON_BICYCLE, 60))).size)
        assertEquals(1, bridge(listOf(a, b)).size)
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}
