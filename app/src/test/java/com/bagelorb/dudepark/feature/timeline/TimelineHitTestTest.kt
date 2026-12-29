package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.analysedTrackOf
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Taps on the Timeline. The screen is 720 px tall and shows 2 hours up to [now], so 1 px is 10 s and 1 minute is 6 px.
 * The gutter is 48 px wide. A tap counts within 24 px.
 */
@Category(TestKind.Logic::class)
class TimelineHitTestTest {
    private val now = Instant.parse("2026-03-10T12:00:00Z")
    private val maxAge = Duration.ofMinutes(2)
    private val viewport = TimelineViewport(ago(120).toEpochMilli(), 2 * 3_600_000L)
    private val x = 100f

    private fun ago(minutes: Long) = now.minusSeconds(minutes * 60)

    private fun estimate(minutesAgo: Long, type: ActivityType = ActivityType.STILL) = ActivityEstimate(ago(minutesAgo), mapOf(type to 90))

    private fun single(minutesAgo: Long, secondsOffset: Long = 0) = TrackPoint.Single(aLoc(time = ago(minutesAgo).plusSeconds(secondsOffset)))

    private fun stationary(startMinutesAgo: Long, endMinutesAgo: Long) = TrackPoint.Stationary(52.0, 5.0, ago(startMinutesAgo), ago(endMinutesAgo), 10, 8f)

    private fun hit(
        x: Float,
        y: Float,
        estimates: List<ActivityEstimate> = emptyList(),
        points: List<TrackPoint> = emptyList(),
        periods: List<ActivityPeriod> = emptyList(),
        nowMillis: Long = now.toEpochMilli(),
    ): TimelineHit? {
        val marks = trackMarks(analysedTrackOf(points, estimates, maxAge).points)
        val data = TimelineData(estimateSpans(estimates, maxAge), marks, oldestMillis = null, periods = periods)
        return hitTest(x, y, TimelineGeometry(48f, viewport, 720f), data, nowMillis, hitRadiusPx = 24f)
    }

    private fun period(startMinutesAgo: Long, endMinutesAgo: Long) =
        ActivityPeriod(ago(startMinutesAgo).toEpochMilli(), ago(endMinutesAgo).toEpochMilli(), ActivityClass.VEHICLE)

    @Test
    fun aTapInsideAnEventFindsItAndNotItsNeighbour() {
        val drive = period(startMinutesAgo = 60, endMinutesAgo = 40)

        // The neighbours touch it at y 360 and 480.
        val periods = listOf(period(80, 60), drive, period(40, 20))

        assertEquals(drive, hit(x, 365f, periods = periods)?.event)
    }

    @Test
    fun anEventTooLowToTouchIsFoundWithin24PixelsAndOneFurtherAwayIsNot() {
        val short = period(startMinutesAgo = 60, endMinutesAgo = 59) // y 360 to 366

        assertEquals(short, hit(x, 390f, periods = listOf(short))?.event)
        assertNull(hit(x, 391f, periods = listOf(short))?.event)
    }

    @Test
    fun aTapInTheGutterHitsNothingAtAll() {
        assertNull(hit(10f, 100f, listOf(estimate(10))))
    }

    @Test
    fun aTapGetsTheEstimateCoveringThatTime() {
        val estimates = listOf(estimate(11, ActivityType.WALKING), estimate(10, ActivityType.IN_VEHICLE))

        val hit = hit(x, 663f, estimates)

        assertEquals(estimates[1], hit?.estimate)
        assertEquals(ago(10).plusSeconds(30).toEpochMilli(), hit?.timeMillis)
    }

    @Test
    fun aTapAfterTheMaxAgeOfTheLastEstimateFindsNoEstimate() {
        val hit = hit(x, 680f, listOf(estimate(10)))

        assertNotNull(hit)
        assertNull(hit?.estimate)
    }

    @Test
    fun aTapOnAnEstimateAlsoFindsTheLocWithin24Pixels() {
        val loc = single(minutesAgo = 10, secondsOffset = 100)

        val hit = hit(x, 663f, listOf(estimate(10)), listOf(loc))

        assertEquals(loc, hit?.mark?.point)
    }

    @Test
    fun aTapHitsALocWithin24Pixels() {
        val loc = single(minutesAgo = 20)

        assertEquals(loc, hit(x, 600f - 23f, points = listOf(loc))?.mark?.point)
    }

    @Test
    fun aTapFurtherThan24PixelsFromAnyLocHitsNothing() {
        val hit = hit(x, 600f - 25f, points = listOf(single(minutesAgo = 20)))

        assertNotNull(hit)
        assertNull(hit?.mark)
        assertNull(hit?.estimate)
    }

    @Test
    fun theNearestOfTwoLocsWins() {
        val near = single(minutesAgo = 20)
        val far = single(minutesAgo = 22)

        // y 600 and 588; a tap at y 595 is 5 px from the first, 7 px from the second.
        assertEquals(near, hit(x, 595f, points = listOf(far, near))?.mark?.point)
    }

    @Test
    fun aTapInsideAStationaryPeriodHitsIt() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        assertEquals(stop, hit(x, 420f, points = listOf(stop))?.mark?.point)
    }

    @Test
    fun aStationaryPeriodIsHitWithin24PixelsOfItsEdge() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        // The period spans y 360 to 480.
        assertEquals(stop, hit(x, 480f + 24f, points = listOf(stop))?.mark?.point)
        assertNull(hit(x, 480f + 25f, points = listOf(stop))?.mark)
    }

    @Test
    fun theHitCarriesTheTimeOfTheTap() {
        assertEquals(now.minusSeconds(1800).toEpochMilli(), hit(x, 540f)?.timeMillis)
    }

    @Test
    fun withNoDataAtAllATapIsNoDataAtThatTime() {
        val hit = hit(x, 540f)

        assertNull(hit?.mark)
        assertNull(hit?.estimate)
    }

    @Test
    fun showOnMapIsNotAvailableWhenNoLocOrStopWasHit() {
        assertNull(hit(x, 540f)?.mapFocus())
    }

    @Test
    fun showOnMapCentresOnTheHitLocAtItsTime() {
        val loc = TrackPoint.Single(aLoc(latitude = 51.5, longitude = 4.25, time = ago(20)))

        assertEquals(MapFocus(51.5, 4.25, ago(20)), hit(x, 600f, points = listOf(loc))?.mapFocus())
    }

    @Test
    fun showOnMapCentresOnTheHitStopAtItsStart() {
        val stop = stationary(startMinutesAgo = 60, endMinutesAgo = 40)

        assertEquals(MapFocus(52.0, 5.0, ago(60)), hit(x, 420f, points = listOf(stop))?.mapFocus())
    }

    @Test
    fun aTapAfterNowFindsNoEstimateHoweverRecentTheLastOneIs() {
        // The estimate counts from y 660 to 672.
        assertNull(hit(x, 666f, listOf(estimate(10)), nowMillis = ago(10).toEpochMilli() + 1)?.estimate)
    }
}
