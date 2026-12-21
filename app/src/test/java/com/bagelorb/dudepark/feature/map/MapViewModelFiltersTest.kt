package com.bagelorb.dudepark.feature.map

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.aFix
import java.time.Clock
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The filter state of [MapViewModel], on fake repositories. */
@OptIn(ExperimentalCoroutinesApi::class)
class MapViewModelFiltersTest {
    private val fixes = FakeLocationFixRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Three fixes at one place, a minute apart: one stationary period when the filter is on. */
    private suspend fun saveAStillPhone() {
        repeat(3) { fixes.save(aFix(time = t0.plusSeconds(60L * it))) }
    }

    private suspend fun ReceiveTurbine<MapUiState>.awaitLoaded(): MapUiState {
        while (true) {
            val state = awaitItem()
            if (state.features != null) return state
        }
    }

    private fun viewModel(handle: SavedStateHandle = SavedStateHandle()) = MapViewModel(fixes, estimates, handle, clock)

    @Test
    fun mergingStationaryPeriodsIsOnByDefault() = runTest {
        saveAStillPhone()

        viewModel().uiState.test {
            val loaded = awaitLoaded()
            assertTrue(loaded.filters.mergeStationary)
            assertEquals(1, loaded.features?.points?.size)
            assertNotNull(loaded.features?.points?.single()?.period)
        }
    }

    @Test
    fun switchingTheFilterOffShowsEveryFixAndOnMergesAgain() = runTest {
        saveAStillPhone()
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(1, awaitLoaded().features?.points?.size)

            vm.setMergeStationary(false)
            val off = awaitItem()
            assertFalse(off.filters.mergeStationary)
            assertEquals(3, off.features?.points?.size)
            assertNull(off.features?.points?.first()?.period)

            vm.setMergeStationary(true)
            assertEquals(1, awaitItem().features?.points?.size)
        }
    }

    @Test
    fun theFilterSurvivesARecreatedViewModelWithTheSameSavedState() = runTest {
        val handle = SavedStateHandle()
        viewModel(handle).setMergeStationary(false)

        assertFalse(viewModel(handle).uiState.value.filters.mergeStationary)
    }
}
