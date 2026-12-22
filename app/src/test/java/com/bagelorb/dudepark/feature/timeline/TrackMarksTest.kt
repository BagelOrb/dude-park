package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Track column's marks and the Canvas's summary. */
class TrackMarksTest {
    private val base = Instant.parse("2026-03-10T12:00:00Z")
    private val maxAge = Duration.ofMinutes(2)

    private fun at(minute: Long) = base.plusSeconds(minute * 60)

    private fun estimate(minute: Long, type: ActivityType) = ActivityEstimate(at(minute), mapOf(type to 90))

    @Test
    fun aSingleFixIsAMarkInTheClassOfItsMatchedEstimate() {
        val marks = trackMarks(listOf(TrackPoint.Single(aFix(time = at(0).plusSeconds(30)))), listOf(estimate(0, ActivityType.WALKING)), maxAge)

        assertEquals(ActivityClass.ON_FOOT, marks.single().activityClass)
        assertEquals(at(0).plusSeconds(30).toEpochMilli(), marks.single().startMillis)
        assertEquals(marks.single().startMillis, marks.single().endMillis)
    }

    @Test
    fun aSingleFixWithoutAnEstimateWithinTheMaxAgeIsUnknown() {
        val marks = trackMarks(listOf(TrackPoint.Single(aFix(time = at(3)))), listOf(estimate(0, ActivityType.WALKING)), maxAge)

        assertEquals(ActivityClass.UNKNOWN, marks.single().activityClass)
    }

    @Test
    fun aSingleFixTakesTheLatestEstimateAtOrBeforeItEvenAtTheMaxAgeExactly() {
        val estimates = listOf(estimate(0, ActivityType.IN_VEHICLE), estimate(1, ActivityType.STILL))

        val marks = trackMarks(listOf(TrackPoint.Single(aFix(time = at(1))), TrackPoint.Single(aFix(time = at(2)))), estimates, maxAge)

        assertEquals(listOf(ActivityClass.STILL, ActivityClass.STILL), marks.map { it.activityClass })
    }

    @Test
    fun aStationaryPeriodSpansItsTimeAndTakesTheIntervalClass() {
        val period = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        val estimates = (0L..9L).map { estimate(it, ActivityType.STILL) }

        val mark = trackMarks(listOf(period), estimates, maxAge).single()

        assertEquals(at(0).toEpochMilli() to at(10).toEpochMilli(), mark.startMillis to mark.endMillis)
        assertEquals(ActivityClass.STILL, mark.activityClass)
    }

    @Test
    fun aStopOfMostlyTiltingWithSomeStillIsStillBecauseUnknownNeverVotes() {
        val period = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        val estimates = (0L..9L).map { estimate(it, if (it < 7) ActivityType.TILTING else ActivityType.STILL) }

        val mark = trackMarks(listOf(period), estimates, maxAge).single()

        assertEquals(ActivityClass.STILL, mark.activityClass)
    }

    @Test
    fun aStopCountsEstimatesThatAreNotInOrderOfTime() {
        val period = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        // Newest first, the older one from long before the stop: a binary search for the stop's estimates then finds none.
        val estimates = listOf(estimate(5, ActivityType.STILL), estimate(-30, ActivityType.IN_VEHICLE))

        val mark = trackMarks(listOf(period), estimates, maxAge).single()

        assertEquals(ActivityClass.STILL, mark.activityClass)
    }

    @Test
    fun marksAreSortedByTime() {
        val marks = trackMarks(listOf(TrackPoint.Single(aFix(time = at(5))), TrackPoint.Single(aFix(time = at(1)))), emptyList(), maxAge)

        assertEquals(listOf(at(1).toEpochMilli(), at(5).toEpochMilli()), marks.map { it.startMillis })
    }

    @Test
    fun theLocsOfAMoveAreMarkedInTheMovesClass() {
        val move = TrackMove(at(0), at(3), 0.0, 80.0)
        val points = (0L..3L).map { TrackPoint.Single(aFix(time = at(it)), move) }
        val estimates = listOf(estimate(0, ActivityType.WALKING), estimate(1, ActivityType.WALKING), estimate(2, ActivityType.STILL))

        val marks = trackMarks(points, estimates, maxAge)

        assertEquals(List(4) { ActivityClass.ON_FOOT }, marks.map { it.activityClass })
    }

    @Test
    fun eachMoveIsOneSpanInItsClass() {
        val first = TrackMove(at(0), at(2), 0.0, 80.0)
        val second = TrackMove(at(5), at(6), 0.0, 80.0)
        val points = listOf(0L to first, 2L to first, 5L to second, 6L to second).map { (minute, move) -> TrackPoint.Single(aFix(time = at(minute)), move) } +
            TrackPoint.Stationary(52.0, 5.0, at(3), at(4), 4, 8f)

        val spans = moveSpans(trackMarks(points, emptyList(), maxAge))

        assertEquals(
            listOf(
                MoveSpan(at(0).toEpochMilli(), at(2).toEpochMilli(), ActivityClass.UNKNOWN),
                MoveSpan(at(5).toEpochMilli(), at(6).toEpochMilli(), ActivityClass.UNKNOWN),
            ),
            spans,
        )
    }

    @Test
    fun aStopThatContainsALoneLocStaysVisibleAfterThatLoc() {
        val points = listOf(
            TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f),
            TrackPoint.Single(aFix(time = at(1))),
            TrackPoint.Single(aFix(time = at(12))),
        )

        val visible = trackMarks(points, emptyList(), maxAge).visibleMarks(at(5).toEpochMilli(), at(8).toEpochMilli())

        assertEquals(at(0).toEpochMilli(), visible.first().startMillis)
    }

    private val viewport = TimelineViewport(at(0).toEpochMilli(), 10 * 60_000L)

    @Test
    fun theSummaryIsTheIntervalClassOfTheVisibleSpan() {
        val estimates = listOf(estimate(-9, ActivityType.IN_VEHICLE), estimate(-8, ActivityType.IN_VEHICLE), estimate(-7, ActivityType.IN_VEHICLE), estimate(-6, ActivityType.STILL))

        assertEquals(ActivityClass.VEHICLE, visibleSummary(viewport, estimateBars(estimates, maxAge), maxAge))
    }

    @Test
    fun anEstimateOutsideTheVisibleSpanDoesNotCount() {
        val estimates = listOf(estimate(-60, ActivityType.IN_VEHICLE), estimate(-1, ActivityType.STILL))

        assertEquals(ActivityClass.STILL, visibleSummary(viewport, estimateBars(estimates, maxAge), maxAge))
    }

    @Test
    fun theSummaryIsNullWhenNothingIsRecordedInTheSpan() {
        assertEquals(null, visibleSummary(viewport, estimateBars(listOf(estimate(-60, ActivityType.STILL)), maxAge), maxAge))
    }

    @Test
    fun theVisibleCullOfMarksKeepsOnlyThoseOverlappingTheSpan() {
        val points = listOf(
            TrackPoint.Single(aFix(time = at(0))),
            TrackPoint.Stationary(52.0, 5.0, at(2), at(5), 4, 8f),
            TrackPoint.Single(aFix(time = at(7))),
            TrackPoint.Single(aFix(time = at(9))),
        )
        val marks = trackMarks(points, emptyList(), maxAge)

        val visible = marks.visibleMarks(at(4).toEpochMilli(), at(8).toEpochMilli())

        assertEquals(listOf(at(2).toEpochMilli(), at(7).toEpochMilli()), visible.map { it.startMillis })
    }
}
