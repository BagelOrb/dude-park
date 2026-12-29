package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeMarkerActions
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/** What [MapViewModel] adds to the marker editing: the shared selection, and whether the sheet offers anything. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelEditsTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private val actions = FakeMarkerActions()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = testMapViewModel(
        FakeLocRepository(),
        FakeActivityEstimateRepository(),
        testSettingsRepository(),
        clock,
        actions = actions,
    )

    @Test
    fun anEditActsOnWhatTheMapSelected() {
        val vm = viewModel()

        vm.select(Selection(10_000, 70_000, SelectionKind.STOP, 52.0, 5.0))
        vm.editing.markParking()

        assertEquals(listOf<FakeMarkerActions.Call>(FakeMarkerActions.Call.AddParkingMark(10_000, LatLon(52.0, 5.0))), actions.calls)
    }

    @Test
    fun nothingCanBeEditedWhileReadOnly() {
        val selection = Selection(0, 60_000, SelectionKind.STOP, 52.0, 5.0)
        val state = MapUiState(filters = viewModel().uiState.value.filters)

        assertTrue(viewModel().actionsFor(selection, state).canMarkParking)
        assertFalse(viewModel().actionsFor(selection, state.copy(readOnly = true)).editable)
    }
}
