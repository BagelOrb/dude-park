package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.TestKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class TimelineDragTest {
    private val minute = 60_000L
    private val height = 1000f
    private val viewport = TimelineViewport(topMillis = 0, spanMillis = 100 * minute) // 10 px per minute
    private val gutter = 48f
    private val inEvents = gutter + 2

    private fun y(minute: Long) = viewport.yOf(minute * this.minute, height)

    private fun selection(from: Long, to: Long) = Selection(from * minute, to * minute, SelectionKind.RANGE)

    private fun target(x: Float, y: Float, selection: Selection?) =
        dragTargetAt(x, y, TimelineGeometry(gutter, viewport, height), selection, reachPx = 12f)

    @Test
    fun snappingTakesTheNearestCandidateWithinTheReachOnly() {
        val candidates = longArrayOf(10, 20, 35)

        assertEquals(20, snapTime(22, candidates, 3))
        assertEquals(20, snapTime(18, candidates, 3))
        assertEquals(28, snapTime(28, candidates, 3))
        assertEquals(35, snapTime(40, candidates, 5))
        assertEquals(5, snapTime(5, longArrayOf(), 100))
    }

    @Test
    fun theSnapReachIsTwelveDpOfTime() {
        // 24 px of 1000 px of 100 minutes.
        assertEquals(minute * 24 / 10, reachMillis(24f, viewport, height))
    }

    @Test
    fun aSelectionHandleIsGrabbedNearItsEnd() {
        val selection = selection(20, 40)

        assertEquals(DragTarget.SelectionEnd, target(inEvents, y(40) + 8, selection))
        assertEquals(DragTarget.SelectionStart, target(inEvents, y(20) - 8, selection))
        assertNull(target(inEvents, y(30), selection))
        assertNull(target(inEvents, y(30), null))
    }

    @Test
    fun aDragPreviewsTheSelection() {
        assertEquals(20 * minute to 50 * minute, DragState(DragTarget.SelectionEnd, 40 * minute, 50 * minute).selectionSpan(selection(20, 40)))
        assertEquals(10 * minute to 40 * minute, DragState(DragTarget.SelectionStart, 20 * minute, 10 * minute).selectionSpan(selection(20, 40)))
        assertEquals(10 * minute to 30 * minute, DragState(null, 30 * minute, 10 * minute).selectionSpan(null))
    }

    @Test
    fun nothingIsGrabbedInTheGutter() {
        assertNull(target(gutter - 1, y(40), selection(20, 40)))
    }

    @Test
    fun halfwayBetweenTwoEndsTheLaterOneIsGrabbed() {
        // 210 px is exactly between the ends.
        assertEquals(DragTarget.SelectionEnd, target(inEvents, 210f, selection(20, 22)))
    }

    @Test
    fun anEndExactlyWithinReachIsGrabbed() {
        assertEquals(DragTarget.SelectionEnd, target(inEvents, y(40) - 12, selection(20, 40)))
        assertNull(target(inEvents, y(40) - 13, selection(20, 40)))
    }
}
