package com.bagelorb.dudepark.feature.timeline

import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineEditingTest {
    private val minute = 60_000L
    private val height = 1000f
    private val viewport = TimelineViewport(topMillis = 100 * minute, spanMillis = 100 * minute) // 10 px per minute
    private val layout = timelineLayout(400f, 48f, 24f, 56f, 8f)
    private val inLabels = layout.labels.startPx + 2
    private val inActivity = layout.activity.startPx + 2

    private fun y(minute: Long) = viewport.yOf(minute * this.minute, height)

    private fun label(id: Long, from: Long, to: Long) = Label(id, from * minute, to * minute, LabelClass.VEHICLE, null, 0, 0)

    private fun selection(from: Long, to: Long) = Selection(from * minute, to * minute, SelectionKind.RANGE)

    private fun target(x: Float, y: Float, selection: Selection?, labels: List<Label>) =
        dragTargetAt(x, y, TimelineGeometry(layout, viewport, height), selection, labels, reachPx = 12f)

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
    fun aSelectionHandleIsGrabbedOutsideTheLabelsLane() {
        val selection = selection(20, 40)

        assertEquals(DragTarget.SelectionEnd, target(inActivity, y(40) + 8, selection, emptyList()))
        assertEquals(DragTarget.SelectionStart, target(inActivity, y(20) - 8, selection, emptyList()))
        assertNull(target(inActivity, y(30), selection, emptyList()))
    }

    @Test
    fun aLabelEdgeIsGrabbedInTheLabelsLaneAndWinsOverTheHandle() {
        val label = label(1, 20, 40)

        assertEquals(DragTarget.LabelEdge(label, atStart = false), target(inLabels, y(40) + 4, selection(20, 40), listOf(label)))
        assertEquals(DragTarget.LabelEdge(label, atStart = true), target(inLabels, y(20) - 4, selection(20, 40), listOf(label)))
        assertNull(target(inActivity, y(20), null, listOf(label)))
    }

    @Test
    fun theSharedEdgeOfTwoTouchingLabelsIsTheirBoundary() {
        val first = label(1, 20, 40)
        val second = label(2, 40, 60)

        assertEquals(DragTarget.Boundary(first, second), target(inLabels, y(40) + 4, selection(20, 40), listOf(first, second)))
        assertEquals(DragTarget.Boundary(first, second), target(inLabels, y(40) - 4, selection(40, 60), listOf(first, second)))
    }

    @Test
    fun aDraggedEdgeKeepsTheMinimumLength() {
        val first = label(1, 20, 40)
        val second = label(2, 40, 60)

        assertEquals(20 * minute + 10_000, DragTarget.LabelEdge(first, atStart = false).clamp(0))
        assertEquals(40 * minute - 10_000, DragTarget.LabelEdge(first, atStart = true).clamp(90 * minute))
        assertEquals(60 * minute - 10_000, DragTarget.Boundary(first, second).clamp(90 * minute))
        assertEquals(20 * minute + 10_000, DragTarget.Boundary(first, second).clamp(0))
    }

    @Test
    fun aDraggedEdgeDoesNotSnapToItself() {
        val first = label(1, 20, 40)
        val second = label(2, 40, 60)

        val candidates = snapCandidates(longArrayOf(30 * minute), listOf(first, second), DragTarget.Boundary(first, second))

        assertEquals(listOf(20 * minute, 30 * minute, 60 * minute), candidates.toList())
    }

    @Test
    fun aDragPreviewsTheMovedEdgesAndTheSelection() {
        val first = label(1, 20, 40)
        val second = label(2, 40, 60)
        val boundary = DragState(DragTarget.Boundary(first, second), 40 * minute, 45 * minute)

        assertEquals(45 * minute, boundary.endOf(first))
        assertEquals(45 * minute, boundary.startOf(second))
        assertEquals(20 * minute, boundary.startOf(first))
        assertNull(boundary.selectionSpan(selection(20, 40)))
        assertEquals(20 * minute to 50 * minute, DragState(DragTarget.SelectionEnd, 40 * minute, 50 * minute).selectionSpan(selection(20, 40)))
        assertEquals(10 * minute to 30 * minute, DragState(null, 30 * minute, 10 * minute).selectionSpan(null))
    }

    @Test
    fun aLabelEdgeIsGrabbedOnlyWhenThatLabelIsSelected() {
        val first = label(1, 20, 40)
        val second = label(2, 50, 60)

        assertNull(target(inLabels, y(40), null, listOf(first, second)))
        assertNull(target(inLabels, y(50), selection(20, 40), listOf(first, second)))
    }

    @Test
    fun noLabelEdgeIsGrabbedWhileReadOnly() {
        val label = label(1, 20, 40)

        val target = dragTargetAt(inLabels, y(40), TimelineGeometry(layout, viewport, height), selection(20, 40), listOf(label), reachPx = 12f, readOnly = true)

        assertEquals(DragTarget.SelectionEnd, target)
    }

    @Test
    fun nothingIsGrabbedInTheGutter() {
        assertNull(target(layout.gutterPx - 1, y(40), selection(20, 40), emptyList()))
    }

    @Test
    fun inTheLabelsLaneOutOfReachOfTheSelectedLabelTheSelectionHandleIsGrabbed() {
        // The selection starts inside the label: that label is selected, and its edges are far from the finger.
        assertEquals(DragTarget.SelectionEnd, target(inLabels, y(30), selection(25, 30), listOf(label(1, 20, 40))))
        assertNull(target(inLabels, y(30), selection(20, 40), listOf(label(1, 20, 40))))
    }

    @Test
    fun halfwayBetweenTwoEdgesTheLaterOneIsGrabbed() {
        val label = label(1, 20, 22)

        // 790 px is exactly between the edges; y(21) is not, in float.
        assertEquals(DragTarget.LabelEdge(label, atStart = false), target(inLabels, 790f, selection(20, 22), listOf(label)))
        assertEquals(DragTarget.SelectionEnd, target(inActivity, 790f, selection(20, 22), emptyList()))
    }

    @Test
    fun anEdgeExactlyWithinReachIsGrabbed() {
        assertEquals(DragTarget.SelectionEnd, target(inActivity, y(40) - 12, selection(20, 40), emptyList()))
        assertNull(target(inActivity, y(40) - 13, selection(20, 40), emptyList()))
        val label = label(1, 20, 40)
        assertEquals(DragTarget.LabelEdge(label, atStart = false), target(inLabels, y(40) - 12, selection(20, 40), listOf(label)))
    }

    @Test
    fun onlyTheDraggedEdgeOfALabelIsLeftOutOfTheSnapCandidates() {
        val labels = listOf(label(1, 20, 40), label(2, 50, 60))
        fun candidates(dragged: DragTarget?, base: LongArray = longArrayOf()) = snapCandidates(base, labels, dragged).map { it / minute }

        assertEquals(listOf(40L, 50L, 60L), candidates(DragTarget.LabelEdge(labels[0], atStart = true)))
        assertEquals(listOf(20L, 50L, 60L), candidates(DragTarget.LabelEdge(labels[0], atStart = false)))
        assertEquals(listOf(20L, 40L, 50L, 60L), candidates(DragTarget.SelectionStart))
        assertEquals(listOf(10L, 20L, 40L, 40L, 50L, 60L, 70L), candidates(null, longArrayOf(10 * minute, 40 * minute, 70 * minute)))
        assertEquals(listOf(20L, 40L, 50L, 70L), candidates(DragTarget.LabelEdge(labels[1], atStart = false), longArrayOf(70 * minute)))
        assertEquals(listOf(10L), snapCandidates(longArrayOf(10 * minute), emptyList(), null).map { it / minute })
    }
}
