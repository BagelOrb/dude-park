package com.bagelorb.dudepark.feature.timeline

import org.junit.Assert.assertEquals
import org.junit.Test

class TimelineZoomTest {
    private val hour = 3_600_000L
    private val now = 100 * hour

    @Test
    fun aZoomChipKeepsTheMiddleOfTheScreen() {
        val view = TimelineViewport(topMillis = 50 * hour, spanMillis = 2 * hour)

        val zoomed = view.withSpan(6 * hour, oldestMillis = 0, nowMillis = now)

        assertEquals(TimelineViewport(52 * hour, 6 * hour), zoomed)
    }

    @Test
    fun atNowAZoomChipKeepsNowAtTheTop() {
        val view = TimelineViewport(topMillis = now, spanMillis = 2 * hour)

        assertEquals(TimelineViewport(now, 24 * hour), view.withSpan(24 * hour, oldestMillis = 0, nowMillis = now))
    }

    @Test
    fun aDoubleTapZoomsInTwiceAroundTheTappedTime() {
        val view = TimelineViewport(topMillis = 50 * hour, spanMillis = 4 * hour)

        val zoomed = view.zoomedBy(2f, focalY = 750f, heightPx = 1000f, oldestMillis = 0, nowMillis = now)

        assertEquals(2 * hour, zoomed.spanMillis)
        assertEquals(view.timeAt(750f, 1000f), zoomed.timeAt(750f, 1000f))
    }

    @Test
    fun aSelectionLongerThanTheScreenZoomsOutToFitAndIsCentred() {
        val view = TimelineViewport(topMillis = now, spanMillis = hour)

        val shown = view.showing(10 * hour, 14 * hour, oldestMillis = 0, nowMillis = now)

        assertEquals(6 * hour, shown.spanMillis)
        assertEquals(12 * hour + 3 * hour, shown.topMillis)
    }

    @Test
    fun aShortSelectionKeepsTheZoom() {
        val view = TimelineViewport(topMillis = now, spanMillis = 2 * hour)

        assertEquals(TimelineViewport(12 * hour + hour, 2 * hour), view.showing(12 * hour, 12 * hour, oldestMillis = 0, nowMillis = now))
    }

    @Test
    fun theViewGoesDownToTheEndOfTheFirstDayOfTheData() {
        val view = TimelineViewport(topMillis = 0, spanMillis = 24 * hour)

        assertEquals(48 * hour, view.clamped(47 * hour, now, firstDayEndMillis = 48 * hour).topMillis)
        assertEquals(34 * hour, view.clamped(10 * hour, now, firstDayEndMillis = 48 * hour).topMillis)
    }

    @Test
    fun aCanvasWithoutHeightStillHasTimes() {
        assertEquals(50 * hour, TimelineViewport(50 * hour, hour).timeAt(0f, 0f))
    }

    @Test
    fun theHeaderLeavesTheCanvasItsHeightAndKeepsAShareForItself() {
        assertEquals(560f, headerMaxHeight(totalPx = 800f, minCanvasPx = 240f), 0.001f)
        assertEquals(90f, headerMaxHeight(totalPx = 300f, minCanvasPx = 240f), 0.001f)
    }
}
