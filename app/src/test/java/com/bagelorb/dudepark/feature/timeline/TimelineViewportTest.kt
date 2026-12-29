package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** The time → y mapping, scrolling, zooming and the clamping to whole days. 720 px of height are 2 hours, so 1 px is 10 s. */
@Category(TestKind.Logic::class)
class TimelineViewportTest {
    private val hour = 3_600_000L
    private val height = 720f

    /** Today is from hour 240 to 264, now is 15:00 and the data starts on the day from hour 192. */
    private val days = TimelineDays(192 * hour, 240 * hour, 264 * hour)
    private val now = 255 * hour
    private val twoHours = TimelineViewport(topMillis = 230 * hour, spanMillis = 2 * hour)

    @Test
    fun theTopEdgeIsAtYZeroAndTimeRunsDownwards() {
        assertEquals(0f, twoHours.yOf(230 * hour, height), 0.001f)
        assertEquals(360f, twoHours.yOf(231 * hour, height), 0.001f)
        assertEquals(720f, twoHours.yOf(232 * hour, height), 0.001f)
    }

    @Test
    fun aTimeEarlierThanTheTopIsAboveTheScreen() {
        assertEquals(-6f, twoHours.yOf(230 * hour - 60_000, height), 0.001f)
    }

    @Test
    fun timeAtIsTheInverseOfYOf() {
        assertEquals(231 * hour, twoHours.timeAt(360f, height))
    }

    @Test
    fun aCanvasWithoutHeightStillHasTimes() {
        assertEquals(230 * hour, twoHours.timeAt(0f, 0f))
    }

    @Test
    fun draggingDownShowsEarlierTimeButNothingBeforeTheFirstDay() {
        assertEquals(230 * hour - 720_000, twoHours.scrolledBy(72f, height, days).topMillis)
        assertEquals(192 * hour, twoHours.scrolledBy(100_000f, height, days).topMillis)
    }

    @Test
    fun draggingUpStopsWhenTheBottomEdgeReachesTheEndOfToday() {
        assertEquals(262 * hour, twoHours.scrolledBy(-100_000f, height, days).topMillis)
    }

    @Test
    fun pinchingKeepsTheTimeUnderTheFocalPointInPlace() {
        val zoomed = twoHours.zoomedBy(factor = 2f, focalY = 540f, heightPx = height, days = days)

        assertEquals(hour, zoomed.spanMillis)
        assertEquals(twoHours.timeAt(540f, height), zoomed.timeAt(540f, height))
    }

    @Test
    fun zoomingStopsAtTenMinutesAndAtTwentyFourHours() {
        assertEquals(10 * 60_000L, twoHours.zoomedBy(1000f, 0f, height, days).spanMillis)
        assertEquals(24 * hour, twoHours.zoomedBy(0.001f, 0f, height, days).spanMillis)
    }

    @Test
    fun zoomingOutPastTheEndOfTodaySlidesTheViewBack() {
        val atTheEnd = TimelineViewport(262 * hour, 2 * hour)

        assertEquals(TimelineViewport(260 * hour, 4 * hour), atTheEnd.zoomedBy(0.5f, 0f, height, days))
    }

    @Test
    fun aZoomChipKeepsTheMiddleOfTheScreen() {
        assertEquals(TimelineViewport(228 * hour, 6 * hour), twoHours.withSpan(6 * hour, days))
    }

    @Test
    fun aSelectionLongerThanTheScreenZoomsOutToFitAndIsCentred() {
        assertEquals(TimelineViewport(219 * hour, 6 * hour), twoHours.showing(220 * hour, 224 * hour, days))
    }

    @Test
    fun aShortSelectionKeepsTheZoom() {
        assertEquals(TimelineViewport(219 * hour, 2 * hour), twoHours.showing(220 * hour, 220 * hour, days))
    }

    @Test
    fun nowIsThreeQuartersDownTheScreen() {
        assertEquals(540f, twoHours.atNow(now, days).yOf(now, height), 0.001f)
    }

    @Test
    fun nowShowsNothingOfYesterdaySoAWholeDayStartsAtMidnight() {
        assertEquals(240 * hour, twoHours.copy(spanMillis = 24 * hour).atNow(now, days).topMillis)
        assertEquals(240 * hour, twoHours.atNow(241 * hour, days).topMillis)
    }

    @Test
    fun theDaysRunFromTheMidnightBeforeTheOldestDataToTheEndOfToday() {
        val days = timelineDays(ms("2026-03-08T21:30:00Z"), ms("2026-03-10T15:00:00Z"), ZoneOffset.UTC)

        assertEquals(TimelineDays(ms("2026-03-08T00:00:00Z"), ms("2026-03-10T00:00:00Z"), ms("2026-03-11T00:00:00Z")), days)
    }

    @Test
    fun withoutDataThereIsOnlyToday() {
        val days = timelineDays(null, ms("2026-03-10T15:00:00Z"), ZoneOffset.UTC)

        assertEquals(TimelineDays(ms("2026-03-10T00:00:00Z"), ms("2026-03-10T00:00:00Z"), ms("2026-03-11T00:00:00Z")), days)
    }

    @Test
    fun aTodayOfTwentyThreeHoursCanBeShownFromItsMidnightOnTheWholeDayZoom() {
        // The clock goes forward in Amsterdam on 29 March: that day is from 23:00Z to 22:00Z.
        val days = timelineDays(ms("2026-03-27T12:00:00Z"), ms("2026-03-29T12:00:00Z"), ZoneId.of("Europe/Amsterdam"))
        val midnight = ms("2026-03-28T23:00:00Z")

        assertEquals(midnight, TimelineViewport(midnight, 24 * hour).clamped(days).topMillis)
    }

    @Test
    fun theHeaderLeavesTheCanvasItsHeightAndKeepsAShareForItself() {
        assertEquals(560f, headerMaxHeight(totalPx = 800f, minCanvasPx = 240f), 0.001f)
        assertEquals(90f, headerMaxHeight(totalPx = 300f, minCanvasPx = 240f), 0.001f)
    }

    private fun ms(time: String) = Instant.parse(time).toEpochMilli()
}
