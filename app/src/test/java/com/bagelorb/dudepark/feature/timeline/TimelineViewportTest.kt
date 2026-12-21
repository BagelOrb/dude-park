package com.bagelorb.dudepark.feature.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

/** The time → y mapping, scrolling, zooming and the clamping to [oldest data, now]. Time is in epoch millis; 720 px of height are 2 hours, so 1 px is 10 s. */
class TimelineViewportTest {
    private val hour = 3_600_000L
    private val height = 720f
    private val now = 1_000 * hour
    private val oldest = now - 10 * hour
    private val twoHours = TimelineViewport(topMillis = now, spanMillis = 2 * hour)

    @Test
    fun theTopEdgeIsAtYZeroAndTimeRunsDownwards() {
        assertEquals(0f, twoHours.yOf(now, height), 0.001f)
        assertEquals(360f, twoHours.yOf(now - hour, height), 0.001f)
        assertEquals(720f, twoHours.yOf(now - 2 * hour, height), 0.001f)
    }

    @Test
    fun aTimeNewerThanTheTopIsAboveTheScreen() {
        assertEquals(-6f, twoHours.yOf(now + 60_000, height), 0.001f)
    }

    @Test
    fun timeAtIsTheInverseOfYOf() {
        assertEquals(now - hour, twoHours.timeAt(360f, height))
    }

    @Test
    fun draggingDownShowsNewerTimeButNeverPastNow() {
        val older = TimelineViewport(now - 5 * hour, 2 * hour)

        assertEquals(now - 5 * hour + 720_000, older.scrolledBy(72f, height, oldest, now).topMillis)
        assertEquals(now, older.scrolledBy(100_000f, height, oldest, now).topMillis)
    }

    @Test
    fun draggingUpStopsWhenTheBottomEdgeReachesTheOldestData() {
        val scrolled = twoHours.scrolledBy(-100_000f, height, oldest, now)

        assertEquals(oldest + 2 * hour, scrolled.topMillis)
    }

    @Test
    fun whenAllDataFitsOnOneScreenTheTopStaysAtNow() {
        val shortData = now - hour

        assertEquals(now, twoHours.scrolledBy(-500f, height, shortData, now).topMillis)
    }

    @Test
    fun withoutDataTheTopStaysAtNow() {
        assertEquals(now, twoHours.scrolledBy(-500f, height, null, now).topMillis)
    }

    @Test
    fun pinchingKeepsTheTimeUnderTheFocalPointInPlace() {
        val zoomed = twoHours.zoomedBy(factor = 2f, focalY = 360f, heightPx = height, oldestMillis = oldest, nowMillis = now)

        assertEquals(hour, zoomed.spanMillis)
        assertEquals(now - hour, zoomed.timeAt(360f, height))
    }

    @Test
    fun zoomingInStopsAtTenMinutes() {
        val zoomed = twoHours.zoomedBy(1000f, 0f, height, oldest, now)

        assertEquals(10 * 60_000L, zoomed.spanMillis)
    }

    @Test
    fun zoomingOutStopsAtTwentyFourHours() {
        val zoomed = twoHours.zoomedBy(0.001f, 0f, height, oldest - 100 * hour, now)

        assertEquals(24 * hour, zoomed.spanMillis)
    }

    @Test
    fun zoomingOutPastTheOldestDataSlidesTheViewBackIntoRange() {
        val atOldest = TimelineViewport(oldest + 2 * hour, 2 * hour)

        val zoomed = atOldest.zoomedBy(0.5f, 720f, height, oldest, now)

        assertEquals(oldest + 4 * hour, zoomed.topMillis)
        assertEquals(4 * hour, zoomed.spanMillis)
    }

    @Test
    fun theViewStartsAtNowWithTwoHoursOnScreen() {
        assertEquals(TimelineViewport(now, 2 * hour), TimelineViewport.initial(now))
    }
}
