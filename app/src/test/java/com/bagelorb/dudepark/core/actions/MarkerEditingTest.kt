package com.bagelorb.dudepark.core.actions

import app.cash.turbine.test
import app.cash.turbine.turbineScope
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.testing.FakeMarkerActions
import com.bagelorb.dudepark.core.testing.FakeMarkerActions.Call
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.classification.ActivityPeriod
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class MarkerEditingTest {
    private val actions = FakeMarkerActions()
    private val selections = SelectionStore()

    private fun TestScope.editing() = MarkerEditing(actions, selections, backgroundScope)

    private fun edit(test: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = test)

    @Test
    fun deletingAMarkOrAPinNeedsNoSelectionAndReportsHowItEnded() = edit {
        val editing = editing()
        actions.outcome = EditOutcome.Edited(EditKind.PARKING_DELETED, 5_000, Undo.None)

        editing.outcomes.test {
            editing.deleteParkingMark(ParkingMark(7, 5_000, 52.1, 5.2, null, 0))
            editing.deleteParkPin(ParkPin(8, 6_000, 52.1, 5.2, Transport.BICYCLE, 0))

            repeat(2) { assertEquals(actions.outcome, awaitItem()) }
            assertEquals(listOf(Call.DeleteParkingMark(7, 5_000), Call.DeleteParkPin(8, 6_000)), actions.calls)
        }
    }

    @Test
    fun withoutASelectionNoParkingMarkIsAdded() = edit {
        val editing = editing()

        editing.outcomes.test {
            editing.markParking()

            expectNoEvents()
            assertEquals(emptyList<Call>(), actions.calls)
        }
    }

    @Test
    fun aParkingMarkIsAddedAtTheSelectionsPlace() = edit {
        val editing = editing()
        selections.select(Selection(5_000, 9_000, SelectionKind.STOP, 52.1, 5.2, accuracyMeters = 7f))

        editing.markParking()

        assertEquals(listOf<Call>(Call.AddParkingMark(5_000, LatLon(52.1, 5.2, 7f))), actions.calls)
    }

    @Test
    fun aParkingMarkNeedsASelectionWithAPlace() = edit {
        val editing = editing()

        editing.outcomes.test {
            selections.select(Selection(0, 60_000, SelectionKind.RANGE))
            editing.markParking()

            assertEquals(EditOutcome.Refused, awaitItem())
            assertEquals(emptyList<Call>(), actions.calls)
        }
    }

    @Test
    fun undoIsPassedOnAndReportsNothing() = edit {
        val editing = editing()

        editing.outcomes.test {
            editing.undo(Undo.Parking(4))

            expectNoEvents()
            assertEquals(listOf<Call>(Call.Undid(Undo.Parking(4))), actions.calls)
        }
    }

    @Test
    fun onlyTheScreenThatEditedHearsTheOutcome() = edit {
        val map = editing()
        val timeline = editing()

        turbineScope {
            val onMap = map.outcomes.testIn(backgroundScope)
            val onTimeline = timeline.outcomes.testIn(backgroundScope)
            map.deleteParkingMark(ParkingMark(7, 5_000, 52.1, 5.2, null, 0))

            assertEquals(EditOutcome.Refused, onMap.awaitItem())
            onTimeline.expectNoEvents()
        }
    }

    @Test
    fun mergingAndUndoingMergesArePassedOn() = edit {
        val ride = ActivityPeriod(1000, 2000, ActivityClass.BICYCLE)
        val editing = editing()

        editing.mergePeriod(ride, ActivityClass.VEHICLE)
        editing.undoMerges(ride)

        assertEquals(listOf(Call.MergePeriod(ride, ActivityClass.VEHICLE), Call.UndoMerges(ride)), actions.calls)
    }
}
