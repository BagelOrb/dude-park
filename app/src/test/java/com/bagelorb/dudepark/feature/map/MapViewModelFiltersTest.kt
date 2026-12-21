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

    private fun north(meters: Double) = 52.0 + meters / METERS_PER_DEGREE

    @Test
    fun theAccuracyFilterAndTheStatisticsStartAtTheirDefaults() = runTest {
        viewModel().uiState.test {
            val filters = awaitItem().filters

            assertTrue(filters.hideInaccurate)
            assertEquals(50f, filters.accuracyLimit)
            assertEquals(0.05, filters.significance, 0.0)
        }
    }

    @Test
    fun fixesWorseThanTheAccuracyLimitAreHiddenUntilTheSwitchIsOff() = runTest {
        fixes.save(aFix(accuracyMeters = 4f, time = t0))
        fixes.save(aFix(latitude = 52.01, accuracyMeters = 60f, time = t0.plusSeconds(60)))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(1, awaitLoaded().features?.points?.size)

            vm.setHideInaccurate(false)
            val off = awaitItem()
            assertFalse(off.filters.hideInaccurate)
            assertEquals(2, off.features?.points?.size)
        }
    }

    @Test
    fun aHigherAccuracyLimitShowsTheFixesBetweenTheOldAndTheNewLimit() = runTest {
        fixes.save(aFix(latitude = 52.01, accuracyMeters = 150f, time = t0))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(0, awaitLoaded().features?.points?.size)

            vm.setAccuracyLimit(200f)
            val raised = awaitItem()
            assertEquals(200f, raised.filters.accuracyLimit)
            assertEquals(1, raised.features?.points?.size)
        }
    }

    @Test
    fun inaccurateFixesAreHiddenBeforeMergingSoTheyDoNotSplitAPeriod() = runTest {
        // 150 m is too vague to join a period: when merging sees it, it splits the period into 2 + 1 + 2 fixes.
        listOf(0L, 1L, 3L, 4L).forEach { fixes.save(aFix(time = t0.plusSeconds(60 * it))) }
        fixes.save(aFix(accuracyMeters = 150f, time = t0.plusSeconds(120)))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(4, awaitLoaded().features?.points?.single()?.period?.fixCount)

            vm.setHideInaccurate(false)
            assertEquals(3, awaitItem().features?.points?.size)
        }
    }

    @Test
    fun theSignificanceLevelDecidesWhetherTwoFixesTwelveMetresApartMerge() = runTest {
        fixes.save(aFix(latitude = north(0.0), accuracyMeters = 5f, time = t0))
        fixes.save(aFix(latitude = north(12.0), accuracyMeters = 5f, time = t0.plusSeconds(60)))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(2, awaitLoaded().features?.points?.size) // 5 %: limit 11.46 m

            vm.setSignificance(0.01) // limit 14.2 m
            val strict = awaitItem()
            assertEquals(0.01, strict.filters.significance, 0.0)
            assertEquals(1, strict.features?.points?.size)
        }
    }

    @Test
    fun theAccuracySettingsSurviveARecreatedViewModelWithTheSameSavedState() = runTest {
        val handle = SavedStateHandle()
        viewModel(handle).apply {
            setHideInaccurate(false)
            setAccuracyLimit(100f)
            setSignificance(0.1)
        }

        val filters = viewModel(handle).uiState.value.filters

        assertFalse(filters.hideInaccurate)
        assertEquals(100f, filters.accuracyLimit)
        assertEquals(0.1, filters.significance, 0.0)
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}
