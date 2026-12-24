package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineDragTest {
    private val minute = 60_000L
    private val height = 1000f
    private val viewport = TimelineViewport(topMillis = 100 * minute, spanMillis = 100 * minute) // 10 px per minute
    private val layout = timelineLayout(400f, 48f, 24f, 56f, 8f)
    private val inActivity = layout.activity.startPx + 2

    private fun y(minute: Long) = viewport.yOf(minute * this.minute, height)

    private fun selection(from: Long, to: Long) = Selection(from * minute, to * minute, SelectionKind.RANGE)

    private fun target(x: Float, y: Float, selection: Selection?) =
        dragTargetAt(x, y, TimelineGeometry(layout, viewport, height), selection, reachPx = 12f)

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

        assertEquals(DragTarget.SelectionEnd, target(inActivity, y(40) + 8, selection))
        assertEquals(DragTarget.SelectionStart, target(inActivity, y(20) - 8, selection))
        assertNull(target(inActivity, y(30), selection))
        assertNull(target(inActivity, y(30), null))
    }

    @Test
    fun aDragPreviewsTheSelection() {
        assertEquals(20 * minute to 50 * minute, DragState(DragTarget.SelectionEnd, 40 * minute, 50 * minute).selectionSpan(selection(20, 40)))
        assertEquals(10 * minute to 40 * minute, DragState(DragTarget.SelectionStart, 20 * minute, 10 * minute).selectionSpan(selection(20, 40)))
        assertEquals(10 * minute to 30 * minute, DragState(null, 30 * minute, 10 * minute).selectionSpan(null))
    }

    @Test
    fun nothingIsGrabbedInTheGutter() {
        assertNull(target(layout.gutterPx - 1, y(40), selection(20, 40)))
    }

    @Test
    fun halfwayBetweenTwoEndsTheLaterOneIsGrabbed() {
        // 790 px is exactly between the ends; y(21) is not, in float.
        assertEquals(DragTarget.SelectionEnd, target(inActivity, 790f, selection(20, 22)))
    }

    @Test
    fun anEndExactlyWithinReachIsGrabbed() {
        assertEquals(DragTarget.SelectionEnd, target(inActivity, y(40) - 12, selection(20, 40)))
        assertNull(target(inActivity, y(40) - 13, selection(20, 40)))
    }
}
