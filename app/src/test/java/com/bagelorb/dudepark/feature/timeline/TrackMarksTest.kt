package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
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

    private fun marksOf(points: List<TrackPoint>, estimates: List<ActivityEstimate>, maxAge: Duration) =
        trackMarks(analysedTrackOf(points, estimates, maxAge).points)

    private fun at(minute: Long) = base.plusSeconds(minute * 60)

    private fun estimate(minute: Long, type: ActivityType) = ActivityEstimate(at(minute), mapOf(type to 90))

    @Test
    fun aSingleLocIsAMarkInItsClass() {
        val marks = marksOf(listOf(TrackPoint.Single(aLoc(time = at(0).plusSeconds(30)))), listOf(estimate(0, ActivityType.WALKING)), maxAge)

        assertEquals(ActivityClass.ON_FOOT, marks.single().activityClass)
        assertEquals(at(0).plusSeconds(30).toEpochMilli(), marks.single().startMillis)
        assertEquals(marks.single().startMillis, marks.single().endMillis)
    }

    @Test
    fun aSingleLocTakesTheLatestEstimateAtOrBeforeItEvenAtTheMaxAgeExactly() {
        val estimates = listOf(estimate(0, ActivityType.IN_VEHICLE), estimate(1, ActivityType.STILL))

        val marks = marksOf(listOf(TrackPoint.Single(aLoc(time = at(1))), TrackPoint.Single(aLoc(time = at(2)))), estimates, maxAge)

        assertEquals(listOf(ActivityClass.STILL, ActivityClass.STILL), marks.map { it.activityClass })
    }

    @Test
    fun aStationaryPeriodSpansItsTimeAndTakesItsClass() {
        val period = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        val estimates = (0L..9L).map { estimate(it, ActivityType.STILL) }

        val mark = marksOf(listOf(period), estimates, maxAge).single()

        assertEquals(at(0).toEpochMilli() to at(10).toEpochMilli(), mark.startMillis to mark.endMillis)
        assertEquals(ActivityClass.STILL, mark.activityClass)
    }

    @Test
    fun aStopOfMostlyTiltingWithSomeStillIsStillBecauseTiltingNeverVotes() {
        val period = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        val estimates = (0L..9L).map { estimate(it, if (it < 7) ActivityType.TILTING else ActivityType.STILL) }

        val mark = marksOf(listOf(period), estimates, maxAge).single()

        assertEquals(ActivityClass.STILL, mark.activityClass)
    }

    @Test
    fun marksAreSortedByTime() {
        val marks = marksOf(listOf(TrackPoint.Single(aLoc(time = at(5))), TrackPoint.Single(aLoc(time = at(1)))), emptyList(), maxAge)

        assertEquals(listOf(at(1).toEpochMilli(), at(5).toEpochMilli()), marks.map { it.startMillis })
    }

    @Test
    fun theLocsOfAMoveWalkedThroughAreMarkedOnFoot() {
        val move = TrackMove(at(0), at(3), 0.0, 80.0)
        // 80 m a minute: a walk.
        val points = (0L..3L).map { TrackPoint.Single(aLoc(latitude = 52.0 + it * 0.00072, time = at(it)), move) }
        val estimates = listOf(estimate(0, ActivityType.WALKING), estimate(1, ActivityType.WALKING), estimate(2, ActivityType.STILL))

        val marks = marksOf(points, estimates, maxAge)

        assertEquals(List(4) { ActivityClass.ON_FOOT }, marks.map { it.activityClass })
    }

    @Test
    fun eachMoveIsOneSpanInItsClass() {
        val first = TrackMove(at(0), at(2), 0.0, 80.0)
        val second = TrackMove(at(5), at(6), 0.0, 80.0)
        val points = listOf(0L to first, 2L to first, 5L to second, 6L to second).map { (minute, move) -> TrackPoint.Single(aLoc(time = at(minute)), move) } +
            TrackPoint.Stationary(52.0, 5.0, at(3), at(4), 4, 8f)
        val track = analysedTrackOf(points, emptyList(), maxAge)

        val spans = moveSpans(track.points, track.pieces)

        assertEquals(
            listOf(
                MoveSpan(at(0).toEpochMilli(), at(2).toEpochMilli(), ActivityClass.STILL),
                MoveSpan(at(5).toEpochMilli(), at(6).toEpochMilli(), ActivityClass.STILL),
            ),
            spans,
        )
    }

    @Test
    fun aMoveIsCutWhereTheClassOfItsPiecesChanges() {
        val move = TrackMove(at(0), at(3), 0.0, 80.0)
        val track = analysedTrackOf((0L..3L).map { TrackPoint.Single(aLoc(time = at(it)), move) }, emptyList(), maxAge)
        val classes = listOf(ActivityClass.ON_FOOT, ActivityClass.ON_FOOT, ActivityClass.VEHICLE)
        val pieces = track.pieces.mapIndexed { i, piece -> piece.copy(activityClass = classes[i]) }

        assertEquals(
            listOf(
                MoveSpan(at(0).toEpochMilli(), at(2).toEpochMilli(), ActivityClass.ON_FOOT),
                MoveSpan(at(2).toEpochMilli(), at(3).toEpochMilli(), ActivityClass.VEHICLE),
            ),
            moveSpans(track.points, pieces),
        )
    }

    @Test
    fun aStopThatContainsALoneLocStaysVisibleAfterThatLoc() {
        val points = listOf(
            TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f),
            TrackPoint.Single(aLoc(time = at(1))),
            TrackPoint.Single(aLoc(time = at(12))),
        )

        val visible = marksOf(points, emptyList(), maxAge).visibleMarks(at(5).toEpochMilli(), at(8).toEpochMilli())

        assertEquals(at(0).toEpochMilli(), visible.first().startMillis)
    }

    private val viewport = TimelineViewport(at(0).toEpochMilli(), 10 * 60_000L)

    private fun period(from: Long, to: Long, activityClass: ActivityClass) =
        ActivityPeriod(at(from).toEpochMilli(), at(to).toEpochMilli(), activityClass)

    @Test
    fun theSummaryIsTheClassWithTheMostPeriodTimeInTheVisibleSpan() {
        val periods = listOf(period(-60, -8, ActivityClass.STILL), period(-8, -3, ActivityClass.VEHICLE), period(-3, 0, ActivityClass.ON_FOOT))

        // Only 2 minutes of the Still period are in the 10 visible ones.
        assertEquals(ActivityClass.VEHICLE, visibleSummary(viewport, periods))
    }

    @Test
    fun theSummaryIsNullWhenNoPeriodIsInTheSpan() {
        assertEquals(null, visibleSummary(viewport, listOf(period(-60, -10, ActivityClass.STILL))))
    }

    @Test
    fun theVisibleCullOfMarksKeepsOnlyThoseOverlappingTheSpan() {
        val points = listOf(
            TrackPoint.Single(aLoc(time = at(0))),
            TrackPoint.Stationary(52.0, 5.0, at(2), at(5), 4, 8f),
            TrackPoint.Single(aLoc(time = at(7))),
            TrackPoint.Single(aLoc(time = at(9))),
        )
        val marks = marksOf(points, emptyList(), maxAge)

        val visible = marks.visibleMarks(at(4).toEpochMilli(), at(8).toEpochMilli())

        assertEquals(listOf(at(2).toEpochMilli(), at(7).toEpochMilli()), visible.map { it.startMillis })
    }
}
