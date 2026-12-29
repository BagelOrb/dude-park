package com.bagelorb.dudepark.core.track

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.core.testing.testDetection
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.classification.testClassification
import com.bagelorb.dudepark.domain.detection.TrackMove
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.detection.detectTrack
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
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
        return log to Tuning(testDetection, mergeStationary, testClassification)
    }

    @Test
    fun withMergingThePointsAreTheDetectedTrack() {
        val (log, tuning) = stillLog(mergeStationary = true)

        val track = analyseTrack(log, tuning)

        assertEquals(detectTrack(log.locs, log.estimates, tuning.detection), track.points.map { it.point })
        assertEquals(listOf(ActivityClass.STILL), track.points.map { it.activityClass })
        assertEquals(listOf(ActivityPeriod(ms(0), ms(19), ActivityClass.STILL)), track.periods)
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
    }

    @Test
    fun thePointsAreInTimeOrder() {
        assertEquals(listOf(at(1), at(3)), analysed(listOf(single(3), single(1))).points.map { it.point.time })
    }

    @Test
    fun aPieceAcrossMoreThanTheMaxGapIsUntrackedAndInNoPeriod() {
        val track = analysed(listOf(single(0), single(1), single(20), single(21)), emptyList())

        assertEquals(listOf(ActivityClass.STILL, null, ActivityClass.STILL), track.pieces.map { it.activityClass })
        assertEquals(
            listOf(ActivityPeriod(ms(0), ms(1), ActivityClass.STILL), ActivityPeriod(ms(20), ms(21), ActivityClass.STILL)),
            track.periods,
        )
    }

    @Test
    fun piecesWithinAMoveNameTheMove() {
        val move = TrackMove(at(0), at(3), 0.0, 80.0)
        val points = (0..3L).map { TrackPoint.Single(aLoc(time = at(it)), move) } + single(4)

        val track = analysed(points)

        assertEquals(listOf(move, move, move, null), track.pieces.map { it.move })
    }

    @Test
    fun theTrackTellsTheEvidenceOfAPoint() {
        val track = analysed(listOf(single(0), single(1)), listOf(estimate(0, ActivityType.WALKING)))

        val shares = track.evidenceOf(0).estimate!!.shares()

        assertEquals(ActivityClass.ON_FOOT, shares.maxBy { it.value }.key)
    }

    @Test
    fun aChangeOfClassificationSettingsAloneKeepsTheDetectedTrack() {
        val (log, tuning) = stillLog(mergeStationary = true)
        val first = analyseTrack(log, tuning)

        val changed = tuning.copy(classification = tuning.classification.copy(estimateWeight = 0.0))
        val second = analyseTrack(log, changed, first)

        assertEquals(changed, second.tuning)
        assertSame(first.points.single().point, second.points.single().point)
    }

    @Test
    fun anotherDetectionSettingOrLogDetectsAgain() {
        val (log, tuning) = stillLog(mergeStationary = true)
        val first = analyseTrack(log, tuning)
        val point = first.points.single().point

        val otherSetting = tuning.copy(detection = tuning.detection.copy(maxGap = Duration.ofMinutes(9)))
        assertNotSame(point, analyseTrack(log, otherSetting, first).points.single().point)
        val sameLocs = TrackLog(null, log.time, log.window, log.locs.toList(), log.estimates)
        assertNotSame(point, analyseTrack(sameLocs, tuning, first).points.single().point)
    }

    @Test
    fun aCancelledRunStops() {
        val (log, tuning) = stillLog(mergeStationary = false)

        assertThrows(CancellationException::class.java) { analyseTrack(log, tuning) { throw CancellationException() } }
    }

    @Test
    fun aCorrectionAloneKeepsTheDetectedTrack() {
        val (log, tuning) = stillLog(mergeStationary = true)
        val first = analyseTrack(log, tuning)
        val period = first.periods.single()

        val correction = ClassCorrection(1, period.startMillis, period.endMillis, ActivityClass.VEHICLE, 0)
        val second = analyseTrack(log.copy(corrections = listOf(correction)), tuning, first)

        assertSame(first.points.single().point, second.points.single().point)
        assertEquals(listOf(period.copy(activityClass = ActivityClass.VEHICLE)), second.periods)
    }
}
