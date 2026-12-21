package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.ui.ActivityClass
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
    fun marksAreSortedByTime() {
        val marks = trackMarks(listOf(TrackPoint.Single(aFix(time = at(5))), TrackPoint.Single(aFix(time = at(1)))), emptyList(), maxAge)

        assertEquals(listOf(at(1).toEpochMilli(), at(5).toEpochMilli()), marks.map { it.startMillis })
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
