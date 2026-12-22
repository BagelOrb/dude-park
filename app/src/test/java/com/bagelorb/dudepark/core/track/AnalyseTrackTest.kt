package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.detectTrack
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class AnalyseTrackTest {
    private val start = Instant.parse("2026-03-10T10:00:00Z")
    private fun at(minute: Long) = start.plusSeconds(minute * 60)
    private fun ms(minute: Long) = at(minute).toEpochMilli()
    private val maxAge = Duration.ofMinutes(2)
    private val maxGap = Duration.ofMinutes(5)

    private fun single(minute: Long) = TrackPoint.Single(aLoc(time = at(minute)))

    private fun estimate(minute: Long, type: ActivityType) = ActivityEstimate(at(minute), mapOf(type to 90))

    private fun analysed(points: List<TrackPoint>, estimates: List<ActivityEstimate> = emptyList()) =
        analysedTrackOf(points, estimates, maxAge, maxGap)

    private fun stillLog(mergeStationary: Boolean): Pair<TrackLog, Tuning> {
        val locs = (0..19L).map { aLoc(time = at(it)) } + aLoc(accuracyMeters = 5000f, time = at(20))
        val estimates = (0..19L).map { estimate(it, ActivityType.STILL) }
        val log = TrackLog(null, TimeFilter.All, TimeWindow(null, null), locs, estimates)
        return log to Tuning(testDetection, mergeStationary)
    }

    @Test
    fun withMergingThePointsAreTheDetectedTrack() {
        val (log, tuning) = stillLog(mergeStationary = true)

        val track = analyseTrack(log, tuning)

        assertEquals(detectTrack(log.locs, log.estimates, tuning.detection), track.points.map { it.point })
        assertEquals(listOf(ActivityClass.STILL), track.points.map { it.activityClass })
        assertEquals(listOf(DetectedSpan(ms(0), ms(19), ActivityClass.STILL)), track.spans)
    }

    @Test
    fun withoutMergingEveryShownLocIsAPointWithItsEstimate() {
        val (log, tuning) = stillLog(mergeStationary = false)

        val track = analyseTrack(log, tuning)

        assertEquals(20, track.points.size) // the inaccurate last loc is hidden
        assertEquals(log.estimates, track.points.map { it.estimate })
        assertEquals(19, track.pieces.size)
    }

    @Test
    fun aPointMatchesTheEstimateAtItsStartAndNoneBeyondTheMaxAge() {
        val track = analysed(listOf(single(2), single(5)), listOf(estimate(0, ActivityType.WALKING)))

        assertEquals(estimate(0, ActivityType.WALKING), track.points[0].estimate)
        assertNull(track.points[1].estimate)
        assertEquals(listOf(ActivityClass.ON_FOOT, ActivityClass.UNKNOWN), track.points.map { it.activityClass })
    }

    @Test
    fun aStopOfMostlyUnknownEstimatesTakesTheClassOfTheRestEverywhere() {
        val stop = TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f)
        val estimates = (0..9L).map { estimate(it, if (it < 7) ActivityType.TILTING else ActivityType.STILL) }

        val track = analysed(listOf(stop), estimates)

        assertEquals(ActivityClass.STILL, track.points.single().activityClass)
        assertEquals(listOf(DetectedSpan(ms(0), ms(10), ActivityClass.STILL)), track.spans)
    }

    @Test
    fun thePointsAreInTimeOrder() {
        assertEquals(listOf(at(1), at(3)), analysed(listOf(single(3), single(1))).points.map { it.point.time })
    }

    @Test
    fun stopsAndPiecesGetTheirRegionClassAndGapsAreUnknown() {
        val points = listOf(
            TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 5, 10f),
            single(12),
            single(30),
        )
        val estimates = (0..11L).map { estimate(it, if (it < 10) ActivityType.STILL else ActivityType.WALKING) }

        val spans = analysed(points, estimates).spans

        assertEquals(
            listOf(
                DetectedSpan(ms(0), ms(10), ActivityClass.STILL),
                DetectedSpan(ms(10), ms(12), ActivityClass.ON_FOOT),
                DetectedSpan(ms(12), ms(30), ActivityClass.UNKNOWN),
            ),
            spans,
        )
    }

    @Test
    fun aLoneLocCoversNothing() {
        assertEquals(emptyList<DetectedSpan>(), analysed(listOf(single(0))).spans)
    }

    @Test
    fun piecesAndLocsWithinAMoveHaveTheClassThatOccursMostOverIt() {
        val move = TrackMove(at(0), at(3), 0.0, 80.0)
        val points = (0..3L).map { TrackPoint.Single(aLoc(time = at(it)), move) }
        val estimates = listOf(estimate(0, ActivityType.WALKING), estimate(1, ActivityType.WALKING), estimate(2, ActivityType.IN_VEHICLE))

        val track = analysed(points, estimates)

        assertEquals(List(4) { ActivityClass.ON_FOOT }, track.points.map { it.activityClass })
        assertEquals(List(3) { ActivityClass.ON_FOOT }, track.pieces.map { it.activityClass })
        assertEquals(List(3) { move }, track.pieces.map { it.move })
        assertEquals(List(3) { ActivityClass.ON_FOOT }, track.spans.map { it.activityClass })
    }

    @Test
    fun theSpansOfALoneLocWithinAStopDoNotOverlap() {
        val points = listOf(TrackPoint.Stationary(52.0, 5.0, at(0), at(20), 20, 5f), single(1), single(21))
        val estimates = (0..19L).map { estimate(it, ActivityType.STILL) } + estimate(20, ActivityType.WALKING)

        assertEquals(
            listOf(DetectedSpan(ms(0), ms(20), ActivityClass.STILL), DetectedSpan(ms(20), ms(21), ActivityClass.ON_FOOT)),
            analysed(points, estimates).spans,
        )
    }

    @Test
    fun aPieceWithoutTimeMakesNoSpan() {
        val points = listOf(TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 10, 8f), single(10))

        assertEquals(listOf(DetectedSpan(ms(0), ms(10), ActivityClass.UNKNOWN)), analysed(points).spans)
    }

    @Test
    fun aCancelledRunStops() {
        val (log, tuning) = stillLog(mergeStationary = false)

        assertThrows(CancellationException::class.java) { analyseTrack(log, tuning) { throw CancellationException() } }
    }
}
