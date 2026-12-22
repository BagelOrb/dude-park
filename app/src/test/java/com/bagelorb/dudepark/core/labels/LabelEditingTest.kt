package com.bagelorb.dudepark.core.labels

import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeLabelActions.Call
import com.bagelorb.dudepark.domain.labels.MergeDirection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LabelEditingTest {
    private val actions = FakeLabelActions()
    private val selections = SelectionStore()

    private fun TestScope.editing() = LabelEditing(actions, selections, backgroundScope)

    private fun labelling(test: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = test)

    private fun range(from: Long, to: Long) = Selection(from, to, SelectionKind.RANGE)

    private fun label(id: Long, from: Long, to: Long) = Label(id, from, to, LabelClass.VEHICLE, note = null, createdMillis = 0, updatedMillis = 0)

    private fun edited(kind: EditKind, from: Long, to: Long) = EditOutcome.Edited(kind, from, to, LabelClass.VEHICLE, Undo.Labels)

    @Test
    fun assignAndClearActOnTheSelectedRangeAndReportHowTheyEnded() = labelling {
        val editing = editing()

        editing.outcomes.test {
            selections.select(range(10_000, 70_000))
            actions.outcome = edited(EditKind.ASSIGNED, 10_000, 70_000)
            editing.assign(LabelClass.VEHICLE, "bus")
            assertEquals(actions.outcome, awaitItem())

            selections.select(range(10_000, 30_000))
            actions.outcome = EditOutcome.Unchanged
            editing.clearLabel()
            assertEquals(EditOutcome.Unchanged, awaitItem())

            assertEquals(listOf(Call.Assign(10_000, 70_000, LabelClass.VEHICLE, "bus"), Call.Clear(10_000, 30_000)), actions.calls)
        }
    }

    @Test
    fun splitMergeAndDeletingAParkingMarkNeedNoSelection() = labelling {
        val editing = editing()

        editing.outcomes.test {
            editing.split(3, 40_000)
            editing.merge(4, MergeDirection.PREVIOUS)
            editing.merge(3, MergeDirection.NEXT)
            editing.deleteParkingMark(ParkingMark(7, 5_000, 52.1, 5.2, null, 0))

            repeat(4) { assertEquals(EditOutcome.Unchanged, awaitItem()) }
            assertEquals(
                listOf(Call.Split(3, 40_000), Call.Merge(4, MergeDirection.PREVIOUS), Call.Merge(3, MergeDirection.NEXT), Call.DeleteParkingMark(7, 5_000)),
                actions.calls,
            )
        }
    }

    @Test
    fun withoutASelectionTheEditsOfTheSelectionDoNothing() = labelling {
        val editing = editing()

        editing.outcomes.test {
            editing.assign(LabelClass.VEHICLE, null)
            editing.clearLabel()
            editing.markParking()

            expectNoEvents()
            assertEquals(emptyList<Call>(), actions.calls)
        }
    }

    @Test
    fun aParkingMarkIsAddedAtTheSelectionsPlace() = labelling {
        val editing = editing()
        selections.select(Selection(5_000, 9_000, SelectionKind.STOP, 52.1, 5.2))

        editing.markParking()

        assertEquals(listOf<Call>(Call.AddParkingMark(5_000, 52.1, 5.2)), actions.calls)
    }

    @Test
    fun aParkingMarkNeedsASelectionWithAPlace() = labelling {
        val editing = editing()

        editing.outcomes.test {
            selections.select(range(0, 60_000))
            editing.markParking()

            assertEquals(EditOutcome.Refused, awaitItem())
            assertEquals(emptyList<Call>(), actions.calls)
        }
    }

    @Test
    fun aResizedLabelStaysSelectedWithItsNewSpan() = labelling {
        val editing = editing()
        actions.outcome = edited(EditKind.RESIZED, 20_000, 90_000)

        editing.resize(label(1, 0, 60_000), 20_000, 95_000)

        assertEquals(listOf<Call>(Call.Resize(1, 20_000, 95_000)), actions.calls)
        // The span the editor reports, not the one that was asked for.
        assertEquals(range(20_000, 90_000), selections.selection.value)
    }

    @Test
    fun aRefusedResizeKeepsTheSelection() = labelling {
        val editing = editing()
        selections.select(range(0, 60_000))
        actions.outcome = EditOutcome.Refused

        editing.resize(label(1, 0, 60_000), 20_000, 60_000)

        assertEquals(range(0, 60_000), selections.selection.value)
    }

    @Test
    fun aMovedBoundaryKeepsTheSelectedOfTheTwoLabelsSelected() = labelling {
        val editing = editing()
        val before = label(1, 0, 60_000)
        val after = label(2, 60_000, 120_000)
        actions.outcome = EditOutcome.Edited(EditKind.MOVED, 90_000, 90_000, null, Undo.Labels)

        selections.select(range(0, 60_000))
        editing.moveBoundary(before, after, 90_000)
        assertEquals(range(0, 90_000), selections.selection.value)

        selections.select(range(60_000, 120_000))
        editing.moveBoundary(before, after, 90_000)
        assertEquals(range(90_000, 120_000), selections.selection.value)

        selections.select(range(200_000, 260_000))
        editing.moveBoundary(before, after, 90_000)
        assertEquals(range(200_000, 260_000), selections.selection.value)

        assertEquals(Call.MoveBoundary(1, 2, 90_000), actions.calls.first())
    }

    @Test
    fun aMovedBoundarySelectsNothingWhenNothingWasSelectedOrTheMoveWasRefused() = labelling {
        val editing = editing()
        val before = label(1, 0, 60_000)
        val after = label(2, 60_000, 120_000)

        actions.outcome = EditOutcome.Edited(EditKind.MOVED, 90_000, 90_000, null, Undo.Labels)
        editing.moveBoundary(before, after, 90_000)
        assertNull(selections.selection.value)

        selections.select(range(0, 60_000))
        actions.outcome = EditOutcome.Refused
        editing.moveBoundary(before, after, 90_000)
        assertEquals(range(0, 60_000), selections.selection.value)
    }

    @Test
    fun undoIsPassedOnAndReportsNothing() = labelling {
        val editing = editing()

        editing.outcomes.test {
            editing.undo(Undo.Parking(4))

            expectNoEvents()
            assertEquals(listOf<Call>(Call.Undid(Undo.Parking(4))), actions.calls)
        }
    }

    @Test
    fun onlyTheScreenThatEditedHearsTheOutcome() = labelling {
        val map = editing()
        val timeline = editing()

        turbineScope {
            val onMap = map.outcomes.testIn(backgroundScope)
            val onTimeline = timeline.outcomes.testIn(backgroundScope)
            map.split(1, 10_000)

            assertEquals(EditOutcome.Unchanged, onMap.awaitItem())
            onTimeline.expectNoEvents()
        }
    }
}
