package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Taps on the Timeline. The screen is 720 px tall and shows 2 hours up to [now], so 1 px is 10 s and 1 minute is 6 px.
 * The lanes of a 400 px wide screen: gutter 0–48, Activity 48–184, Detection 192–216, then Labels and Speed. A tap counts within 24 px.
 */
class TimelineHitTestTest {
    private val now = Instant.parse("2026-03-10T12:00:00Z")
    private val maxAge = Duration.ofMinutes(2)
    private val viewport = TimelineViewport(now.toEpochMilli(), 2 * 3_600_000L)
    private val layout = timelineLayout(widthPx = 400f, gutterPx = 48f, detectionPx = 24f, speedPx = 56f, gapPx = 8f)
    private val activityX = 100f
    private val trackX = 204f

    private fun ago(minutes: Long) = now.minusSeconds(minutes * 60)

    private fun estimate(minutesAgo: Long, type: ActivityType = ActivityType.STILL) = ActivityEstimate(ago(minutesAgo), mapOf(type to 90))

    private fun single(minutesAgo: Long, secondsOffset: Long = 0) = TrackPoint.Single(aLoc(time = ago(minutesAgo).plusSeconds(secondsOffset)))

    private fun stationary(startMinutesAgo: Long, endMinutesAgo: Long) = TrackPoint.Stationary(52.0, 5.0, ago(startMinutesAgo), ago(endMinutesAgo), 10, 8f)

    private fun hit(x: Float, y: Float, estimates: List<ActivityEstimate> = emptyList(), points: List<TrackPoint> = emptyList()) =
        hitTest(x, y, TimelineGeometry(layout, viewport, 720f), estimateBars(estimates, maxAge), trackMarks(analysedTrackOf(points, estimates, maxAge).points), hitRadiusPx = 24f)

    @Test
    fun aTapInTheGutterHitsNothingAtAll() {
        assertNull(hit(10f, 100f, listOf(estimate(10))))
    }

    @Test
    fun aTapInTheActivityColumnGetsTheEstimateCoveringThatTime() {
        val estimates = listOf(estimate(11, ActivityType.WALKING), estimate(10, ActivityType.IN_VEHICLE))

        val hit = hit(activityX, 57f, estimates)

        assertEquals(estimates[1], hit?.estimate)
        assertEquals(ago(10).plusSeconds(30).toEpochMilli(), hit?.timeMillis)
    }

    @Test
    fun aTapAfterTheMaxAgeOfTheLastEstimateFindsNoEstimate() {
        val hit = hit(activityX, 40f, listOf(estimate(10)))

        assertNotNull(hit)
        assertNull(hit?.estimate)
    }

    @Test
    fun aTapOnAnEstimateAlsoFindsTheLocWithin24Pixels() {
        val loc = single(minutesAgo = 10, secondsOffset = 100)

        val hit = hit(activityX, 57f, listOf(estimate(10)), listOf(loc))

        assertEquals(loc, hit?.mark?.point)
    }

    @Test
    fun aTapInTheTrackColumnHitsALocWithin24Pixels() {
        val loc = single(minutesAgo = 20)

        assertEquals(loc, hit(trackX, 120f + 23f, points = listOf(loc))?.mark?.point)
    }

    @Test
    fun aTapInTheTrackColumnFurtherThan24PixelsFromAnyLocHitsNothing() {
        val hit = hit(trackX, 120f + 25f, points = listOf(single(minutesAgo = 20)))

        assertNotNull(hit)
        assertNull(hit?.mark)
        assertNull(hit?.estimate)
    }

    @Test
    fun theNearestOfTwoLocsWins() {
        val near = single(minutesAgo = 20)
        val far = single(minutesAgo = 22)

        // y 120 and 132; a tap at y 125 is 5 px from the first, 7 px from the second.
        assertEquals(near, hit(trackX, 125f, points = listOf(far, near))?.mark?.point)
    }

    @Test
    fun aTapInsideAStationaryPeriodHitsIt() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        assertEquals(stop, hit(trackX, 300f, points = listOf(stop))?.mark?.point)
    }

    @Test
    fun aStationaryPeriodIsHitWithin24PixelsOfItsEdge() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        // The period spans y 240 to 360.
        assertEquals(stop, hit(trackX, 240f - 24f, points = listOf(stop))?.mark?.point)
        assertNull(hit(trackX, 240f - 25f, points = listOf(stop))?.mark)
    }

    @Test
    fun theHitCarriesTheTimeOfTheTap() {
        assertEquals(now.minusSeconds(1800).toEpochMilli(), hit(trackX, 180f)?.timeMillis)
    }

    @Test
    fun withNoDataAtAllATapInTheTrackColumnIsNoDataAtThatTime() {
        val hit = hit(trackX, 180f)

        assertNull(hit?.mark)
        assertNull(hit?.estimate)
    }

    @Test
    fun showOnMapIsNotAvailableWhenNoLocOrStopWasHit() {
        assertNull(hit(trackX, 180f)?.mapFocus())
    }

    @Test
    fun showOnMapCentresOnTheHitLocAtItsTime() {
        val loc = TrackPoint.Single(aLoc(latitude = 51.5, longitude = 4.25, time = ago(20)))

        assertEquals(MapFocus(51.5, 4.25, ago(20)), hit(trackX, 120f, points = listOf(loc))?.mapFocus())
    }

    @Test
    fun showOnMapCentresOnTheHitStopAtItsStart() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        assertEquals(MapFocus(52.0, 5.0, ago(60)), hit(trackX, 300f, points = listOf(stop))?.mapFocus())
    }
}
