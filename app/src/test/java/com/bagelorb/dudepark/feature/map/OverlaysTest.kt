package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.domain.detection.DetectedSpan
import com.bagelorb.dudepark.domain.labels.Agreement
import com.bagelorb.dudepark.domain.labels.Stretch
import com.bagelorb.dudepark.domain.labels.disagreements
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlaysTest {
    private val maxGap = Duration.ofMinutes(5)

    // stop 0–100, piece to 200 (vehicle), loc 200, gap of 800 s to loc 1000, loc 1000 → 1060 (on foot)
    private val points = listOf(stop(0, 100), loc(200, 52.01), loc(1000, 52.02), loc(1060, 52.03))
    private val drawn = features(points, ActivityClass.VEHICLE, ActivityClass.UNKNOWN, ActivityClass.ON_FOOT)

    private fun span(from: Long, to: Long, activityClass: ActivityClass) = DetectedSpan(from * 1000, to * 1000, activityClass)

    @Test
    fun theDetectedSpansAreTheStopsAndTheLinePieces() {
        assertEquals(
            listOf(span(0, 100, ActivityClass.STILL), span(100, 200, ActivityClass.VEHICLE), span(200, 1000, ActivityClass.UNKNOWN), span(1000, 1060, ActivityClass.ON_FOOT)),
            detectionSpans(drawn),
        )
    }

    @Test
    fun aPieceWithoutTimeMakesNoSpan() {
        val touching = features(listOf(stop(0, 100), loc(100, 52.01)), ActivityClass.VEHICLE)

        assertEquals(listOf(span(0, 100, ActivityClass.STILL)), detectionSpans(touching))
    }

    @Test
    fun disagreementsAreTheComparedStretchesWithAnotherClass() {
        val spans = detectionSpans(drawn)
        val labels = listOf(label(50, 1100, LabelClass.VEHICLE))

        // 50–100 STILL differs, 100–200 agrees, 200–1000 Unknown, 1000–1060 On foot differs, after that not covered
        assertEquals(listOf(Stretch(50_000, 100_000), Stretch(1_000_000, 1_060_000)), disagreements(labels, spans))
    }

    @Test
    fun touchingDisagreementsJoin() {
        val spans = listOf(span(0, 100, ActivityClass.STILL), span(100, 200, ActivityClass.ON_FOOT))

        assertEquals(listOf(Stretch(0, 200_000)), disagreements(listOf(label(0, 200, LabelClass.VEHICLE)), spans))
    }

    @Test
    fun countsAreTheStopsAndTheMovesOfTheSegmentation() {
        val first = move(150, 160)
        val second = move(400, 460)
        val track = listOf(stop(0, 100), loc(150, move = first), loc(155), loc(160, move = first), stop(200, 300), loc(400, move = second), loc(460, move = second))

        assertEquals(TrackCounts(2, 2), trackCounts(track))
        assertEquals(TrackCounts(2, 0), trackCounts(listOf(stop(0, 100), loc(150), stop(200, 300))))
        assertEquals(TrackCounts(0, 0), trackCounts(emptyList()))
    }

    @Test
    fun aTickSitsWhereAStopAndAMoveMeet() {
        val before = move(0, 0)
        val after = move(160, 160)
        val track = listOf(loc(0, 51.99, move = before), stop(60, 100, 52.0), loc(160, 52.01, move = after))

        val ticks = segmentTicks(track, maxGap)

        assertEquals(listOf(60_000L, 100_000L), ticks.map { it.timeMillis })
        assertEquals(GeoPoint(52.0, 5.0), ticks[0].position)
        // Each points away from the stop along its piece, so the tick can be moved off the stop's dot.
        assertEquals(180f, ticks[0].bearingDegrees, 0.5f) // back south, where the track came from
        assertEquals(0f, ticks[1].bearingDegrees, 0.5f) // on northwards
    }

    @Test
    fun aLoneLocBetweenAStopAndAMoveDoesNotHideTheirBoundary() {
        val after = move(200, 260)
        val track = listOf(stop(0, 100, 52.0), loc(150, 51.99), loc(200, 52.01, move = after), loc(260, 52.02, move = after))

        val ticks = segmentTicks(track, maxGap)

        assertEquals(listOf(100_000L), ticks.map { it.timeMillis })
        assertEquals(180f, ticks[0].bearingDegrees, 0.5f) // along the piece the map draws from the stop
    }

    @Test
    fun noTickWithoutAMoveOrAcrossARecordingGapOrWithoutAStop() {
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(stop(0, 100), loc(150, 52.01), stop(200, 300, 52.02)), maxGap))
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(stop(0, 100), loc(2000, 52.01, move = move(2000, 2000))), maxGap))
        assertEquals(emptyList<SegmentTick>(), segmentTicks(listOf(loc(0, move = move(0, 60)), loc(60, 52.01, move = move(0, 60))), maxGap))
    }

    @Test
    fun ticksAreHiddenWithTheSegmentsOrTheDetectionLayer() {
        assertTrue(MapLayers().ticks)
        assertFalse(MapLayers(segments = false).ticks)
        assertFalse(MapLayers(detection = false).ticks)
    }

    @Test
    fun aLabelBandFollowsTheTrackUnderTheLabel() {
        val bands = labelBands(points, listOf(label(150, 200, LabelClass.BICYCLE), label(10, 90, LabelClass.STILL), label(5000, 6000, LabelClass.VEHICLE)))

        assertEquals(listOf(LabelClass.BICYCLE, LabelClass.STILL), bands.map { it.labelClass })
        assertEquals(2, bands[0].path.size)
        assertEquals(listOf(GeoPoint(52.0, 5.0)), bands[1].path)
    }

    @Test
    fun theAgreementCardShowsPercentHoursAndCounts() {
        val labels = listOf(label(0, 100, LabelClass.STILL), label(100, 200, LabelClass.BICYCLE), label(200, 3800, LabelClass.ON_FOOT))
        val result = Agreement.compute(labels, detectionSpans(drawn), TimeWindow(null, null))

        val card = agreementCard(result, TrackCounts(1, 2), previous = null)

        // compared: 100 (agrees) + 100 (bicycle vs vehicle) + 60 (on foot, agrees) = 160 of 260 s
        assertEquals(62, card.percent)
        assertNull(card.previousPercent)
        assertEquals(3800 / 3600.0, card.labelledHours, 1e-9)
        assertEquals(800 / 3600.0, card.unknownHours, 1e-9)
        assertEquals(1 to 2, card.stops to card.moves)
    }

    @Test
    fun theCardShowsTheChangeFromThePreviousAgreement() {
        val spans = listOf(span(0, 100, ActivityClass.STILL))
        val before = Agreement.compute(listOf(label(0, 100, LabelClass.VEHICLE)), spans, TimeWindow(null, null))
        val after = Agreement.compute(listOf(label(0, 100, LabelClass.STILL)), spans, TimeWindow(null, null))

        val card = agreementCard(after, TrackCounts(0, 0), before)

        assertEquals(100, card.percent)
        assertEquals(0, card.previousPercent)
    }

    @Test
    fun nothingLabelledHasNoPercent() {
        val card = agreementCard(Agreement.compute(emptyList(), emptyList(), TimeWindow(null, null)), TrackCounts(0, 0), previous = null)

        assertNull(card.percent)
    }

    @Test
    fun theMapAndTheTimelineBuildTheSameDetectedSpans() {
        val start = java.time.Instant.parse("2026-03-10T10:00:00Z")
        fun at(minute: Long) = start.plusSeconds(minute * 60)
        val points = listOf(
            com.bagelorb.dudepark.domain.detection.TrackPoint.Stationary(52.0, 5.0, at(0), at(10), 5, 10f),
            com.bagelorb.dudepark.domain.detection.TrackPoint.Single(com.bagelorb.dudepark.core.testing.aLoc(time = at(12))),
            com.bagelorb.dudepark.domain.detection.TrackPoint.Stationary(52.1, 5.0, at(14), at(20), 5, 10f),
            com.bagelorb.dudepark.domain.detection.TrackPoint.Single(com.bagelorb.dudepark.core.testing.aLoc(time = at(40))),
        )
        val estimates = (0..21L).map {
            com.bagelorb.dudepark.core.model.ActivityEstimate(
                at(it), mapOf((if (it % 3 == 0L) com.bagelorb.dudepark.core.model.ActivityType.STILL else com.bagelorb.dudepark.core.model.ActivityType.WALKING) to 90),
            )
        }
        val maxAge = java.time.Duration.ofMinutes(2)
        val maxGap = java.time.Duration.ofMinutes(5)

        val onTheMap = detectionSpans(buildMapFeatures(points, estimates, maxAge, maxGap))

        assertEquals(com.bagelorb.dudepark.domain.detection.detectedSpans(points, estimates, maxAge, maxGap), onTheMap)
    }
}
