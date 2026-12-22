package com.bagelorb.dudepark.feature.map

import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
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

/** What [MapViewModel] adds to the label editing: the shared selection, and whether the sheet offers anything. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelEditsTest {
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private val actions = FakeLabelActions()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = MapViewModel(
        FakeLocationFixRepository(),
        FakeActivityEstimateRepository(),
        testSettingsRepository(),
        clock,
        MapSources(actions = actions, compute = Dispatchers.Unconfined),
    )

    @Test
    fun anEditActsOnWhatTheMapSelected() {
        val vm = viewModel()

        vm.select(Selection(10_000, 70_000, SelectionKind.RANGE))
        vm.editing.assign(LabelClass.VEHICLE, "bus")

        assertEquals(listOf<FakeLabelActions.Call>(FakeLabelActions.Call.Assign(10_000, 70_000, LabelClass.VEHICLE, "bus")), actions.calls)
    }

    @Test
    fun nothingCanBeEditedWhileReadOnly() {
        val selection = Selection(0, 60_000, SelectionKind.STOP, 52.0, 5.0)
        val state = MapUiState(filters = viewModel().uiState.value.filters)

        assertTrue(viewModel().actionsFor(selection, state, null).canAssign)
        assertFalse(viewModel().actionsFor(selection, state.copy(readOnly = true), null).editable)
    }
}
