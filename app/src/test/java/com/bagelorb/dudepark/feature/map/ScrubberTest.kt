package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ScrubberTest {
    private val geometry = ScrubberGeometry(1_000, 2_000, widthPx = 220f, insetPx = 10f)

    @Test
    fun timeAndXMapLinearlyInsideTheInsets() {
        assertEquals(10f, geometry.x(1_000), 0f)
        assertEquals(110f, geometry.x(1_500), 0f)
        assertEquals(210f, geometry.x(2_000), 0f)
        assertEquals(1_500, geometry.time(110f))
    }

    @Test
    fun outsideTheBarIsClamped() {
        assertEquals(1_000, geometry.time(-50f))
        assertEquals(2_000, geometry.time(999f))
        assertEquals(10f, geometry.x(0), 0f)
    }

    @Test
    fun aSingleMomentSitsAtTheStart() {
        val single = ScrubberGeometry(5, 5, widthPx = 220f, insetPx = 10f)

        assertEquals(10f, single.x(5), 0f)
        assertEquals(5, single.time(100f))
    }

    @Test
    fun theRangeSpansTheFirstStartToTheLastEnd() {
        assertEquals(0L to 100_000L, scrubberRange(listOf(loc(0), stop(50, 100))))
        assertNull(scrubberRange(emptyList()))
    }

    private fun drag(x: Float, y: Float, selection: com.bagelorb.dudepark.core.selection.Selection?) =
        scrubberDrag(x, y, barY = 20f, geometry, selection, touchPx = 24f)

    @Test
    fun belowTheBarNearAHandleTheHandleIsDragged() {
        val selection = rangeSelection(1_200, 1_800)

        assertEquals(ScrubberDrag.START_HANDLE, drag(geometry.x(1_200), 30f, selection))
        assertEquals(ScrubberDrag.END_HANDLE, drag(geometry.x(1_800) + 5, 30f, selection))
    }

    @Test
    fun aboveTheBarOrFarFromAHandleThePlayheadIsDragged() {
        val selection = rangeSelection(1_200, 1_800)

        assertEquals(ScrubberDrag.PLAYHEAD, drag(geometry.x(1_200), 10f, selection))
        assertEquals(ScrubberDrag.PLAYHEAD, drag(geometry.x(1_500), 30f, selection))
    }

    @Test
    fun withoutASelectionTheHandlesAreAtTheEnds() {
        assertEquals(ScrubberDrag.START_HANDLE, drag(12f, 30f, null))
        assertEquals(ScrubberDrag.END_HANDLE, drag(208f, 30f, null))
    }

    @Test
    fun playingMovesTheHeadBySpeedTimesElapsed() {
        assertEquals(PlaybackStep(1_100, true), advancePlayback(1_000, 100, PlaybackSpeed.REAL, 1_000_000))
        assertEquals(PlaybackStep(7_000, true), advancePlayback(1_000, 100, PlaybackSpeed.MINUTE, 1_000_000))
        assertEquals(PlaybackStep(61_000, true), advancePlayback(1_000, 100, PlaybackSpeed.TEN_MINUTES, 1_000_000))
    }

    @Test
    fun playingStopsAtTheEnd() {
        assertEquals(PlaybackStep(5_000, false), advancePlayback(4_000, 100, PlaybackSpeed.MINUTE, 5_000))
    }

    @Test
    fun nextAndPreviousAreStrict() {
        val times = listOf(10L, 20L, 30L)

        assertEquals(30L, nextAfter(times, 20))
        assertEquals(10L, previousBefore(times, 20))
        assertNull(nextAfter(times, 30))
        assertNull(previousBefore(times, 10))
    }
}
