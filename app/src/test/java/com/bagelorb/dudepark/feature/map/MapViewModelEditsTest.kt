package com.bagelorb.dudepark.feature.map

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.labels.EditKind
import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import com.bagelorb.dudepark.core.labels.Undo
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.labels.MergeDirection
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The edits of the action sheet through [MapViewModel], on the real label editor and an in-memory database. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class MapViewModelEditsTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private lateinit var database: DudeParkDatabase
    private lateinit var sources: MapSources

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DudeParkDatabase::class.java).allowMainThreadQueries().build()
        val marks = RoomParkingMarkRepository(database.parkingMarkDao(), clock)
        val editor = LabelEditor(database, clock) { Duration.ofMinutes(5) }
        sources = MapSources(labels = RoomLabelRepository(database.labelDao()), parkingMarks = marks, actions = LabelActions(editor, marks))
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(with: MapSources = sources) =
        MapViewModel(FakeLocationFixRepository(), FakeActivityEstimateRepository(), testSettingsRepository(), clock, with)

    private suspend fun labels() = database.labelDao().getAll().sortedBy { it.startMillis }

    private fun range(from: Long, to: Long) = Selection(from, to, SelectionKind.RANGE)

    private suspend fun ReceiveTurbine<EditOutcome>.awaitEdit() = awaitItem() as EditOutcome.Edited

    @Test
    fun assignAndClearActOnTheSelectedRangeAndUndoTakesTheEditBack() = runTest {
        val vm = viewModel()

        vm.edits.test {
            vm.select(range(10_000, 70_000))
            vm.assign(LabelClass.VEHICLE, "bus")
            assertEquals(EditOutcome.Edited(EditKind.ASSIGNED, 10_000, 70_000, LabelClass.VEHICLE, Undo.Labels), awaitItem())
            assertEquals(listOf(10_000L to 70_000L), labels().map { it.startMillis to it.endMillis })
            assertEquals("bus", labels().single().note)

            vm.select(range(10_000, 30_000))
            vm.clearLabel()
            assertEquals(EditKind.CLEARED, awaitEdit().kind)
            assertEquals(listOf(30_000L to 70_000L), labels().map { it.startMillis to it.endMillis })

            vm.undo(Undo.Labels)
            sources.labels.observeBetween(TimeWindow(null, null)).test {
                while (awaitItem().singleOrNull()?.startMillis != 10_000L) Unit
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun splitAndMergeGoThrough() = runTest {
        val vm = viewModel()

        vm.edits.test {
            vm.select(range(0, 100_000))
            vm.assign(LabelClass.ON_FOOT, null)
            awaitEdit()

            vm.split(labels().single().id, 40_000)
            assertEquals(EditKind.SPLIT, awaitEdit().kind)
            assertEquals(listOf(0L, 40_000L), labels().map { it.startMillis })

            vm.merge(labels().last().id, MergeDirection.PREVIOUS)
            assertEquals(EditKind.MERGED, awaitEdit().kind)
            assertEquals(listOf(0L to 100_000L), labels().map { it.startMillis to it.endMillis })
        }
    }

    @Test
    fun aParkingMarkIsAddedAtTheSelectionsPlaceAndDeleted() = runTest {
        val vm = viewModel()

        vm.edits.test {
            vm.select(Selection(5_000, 9_000, SelectionKind.STOP, 52.1, 5.2))
            vm.markParking()
            assertEquals(EditKind.PARKING_ADDED, awaitEdit().kind)
            val mark = sources.parkingMarks.let { database.parkingMarkDao().getAll().single() }
            assertEquals(Triple(5_000L, 52.1, 5.2), Triple(mark.timeMillis, mark.lat, mark.lon))

            vm.deleteParkingMark(com.bagelorb.dudepark.core.model.ParkingMark(mark.id, mark.timeMillis, mark.lat, mark.lon, null, 0))
            assertEquals(EditKind.PARKING_DELETED, awaitEdit().kind)
            assertTrue(database.parkingMarkDao().getAll().isEmpty())
        }
    }

    @Test
    fun aParkingMarkNeedsASelectionWithAPlace() = runTest {
        val vm = viewModel()

        vm.edits.test {
            vm.select(range(0, 60_000))
            vm.markParking()

            assertEquals(EditOutcome.Refused, awaitItem())
            assertTrue(database.parkingMarkDao().getAll().isEmpty())
        }
    }

    @Test
    fun nothingCanBeEditedWhileReadOnlyOrWithoutActions() {
        val selection = Selection(0, 60_000, SelectionKind.STOP, 52.0, 5.0)
        val state = MapUiState(filters = viewModel().uiState.value.filters)

        assertTrue(viewModel().actionsFor(selection, state, null).canAssign)
        assertFalse(viewModel().actionsFor(selection, state.copy(readOnly = true), null).editable)
        assertFalse(viewModel(MapSources()).actionsFor(selection, state, null).editable)
    }
}
