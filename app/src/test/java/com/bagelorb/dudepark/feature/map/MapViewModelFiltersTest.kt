package com.bagelorb.dudepark.feature.map

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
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
import org.junit.experimental.categories.Category

/** The filter state of [MapViewModel], on fake repositories. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelFiltersTest {
    private val locs = FakeLocRepository()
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

    /** Three locs at one place, a minute apart: one stationary period when the filter is on. */
    private suspend fun saveAStillPhone() {
        repeat(3) { locs.save(aLoc(time = t0.plusSeconds(60L * it))) }
    }

    private suspend fun ReceiveTurbine<MapUiState>.awaitLoaded(): MapUiState {
        while (true) {
            val state = awaitItem()
            if (state.features != null) return state
        }
    }

    private val store = InMemorySettingsStore()
    // The stops of these tests have 3 or 4 locs: the filters are under test, not the fewest locs of a stop.
    private val settings = testSettingsRepository(store, overrides = mapOf(SettingKeys.MIN_STOP_LOCS.name to 3))

    private fun viewModel() = testMapViewModel(locs, estimates, settings, clock)

    /** A view model on a new settings repository over the same file: the app after a restart. */
    private fun viewModelAfterRestart() = testMapViewModel(locs, estimates, testSettingsRepository(store), clock)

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
    fun switchingTheFilterOffShowsEveryLocAndOnMergesAgain() = runTest {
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
    fun theFilterSurvivesARestartOfTheApp() = runTest {
        viewModel().setMergeStationary(false)

        assertFalse(viewModelAfterRestart().uiState.value.filters.mergeStationary)
    }

    private fun north(meters: Double) = 52.0 + meters / METERS_PER_DEGREE

    @Test
    fun theAccuracyFilterAndTheStatisticsStartAtTheirDefaults() = runTest {
        viewModel().uiState.test {
            val filters = awaitItem().filters

            assertTrue(filters.hideInaccurate)
            assertEquals(50, filters.accuracyLimitMeters)
            assertEquals(5.0, filters.significancePercent, 0.0)
        }
    }

    @Test
    fun locsWorseThanTheAccuracyLimitAreHiddenUntilTheSwitchIsOff() = runTest {
        locs.save(aLoc(accuracyMeters = 4f, time = t0))
        locs.save(aLoc(latitude = 52.01, accuracyMeters = 60f, time = t0.plusSeconds(60)))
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
    fun aHigherAccuracyLimitShowsTheLocsBetweenTheOldAndTheNewLimit() = runTest {
        locs.save(aLoc(latitude = 52.01, accuracyMeters = 150f, time = t0))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(0, awaitLoaded().features?.points?.size)

            vm.releaseSlider("detection.accuracyLimitMeters", 200)
            val raised = awaitItem()
            assertEquals(200, raised.filters.accuracyLimitMeters)
            assertEquals(1, raised.features?.points?.size)
        }
    }

    @Test
    fun hiddenInaccurateLocsAreNotShownNorCountedButShownOnesBecomeOutliers() = runTest {
        // 150 m is too vague to be fitted: between two stops in one place it is a bridged outlier when shown; hidden, it is not counted.
        listOf(0L, 1L, 2L, 10L, 11L, 12L).forEach { locs.save(aLoc(time = t0.plusSeconds(60 * it))) }
        locs.save(aLoc(accuracyMeters = 150f, time = t0.plusSeconds(6 * 60)))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(6, awaitLoaded().features?.points?.single()?.period?.locCount)

            vm.setHideInaccurate(false)
            val shown = awaitItem().features?.points?.single()?.period
            assertEquals(7, shown?.locCount)
            assertEquals(1, shown?.outlierCount)
        }
    }

    /** The segmentation uses no significance level; bridging does. */
    @Test
    fun theSignificanceLevelDecidesWhetherTwoStopsTwelveMetresApartMerge() = runTest {
        (0L until 3L).forEach { locs.save(aLoc(latitude = north(0.0), accuracyMeters = 5f, time = t0.plusSeconds(60 * it))) }
        (10L until 13L).forEach { locs.save(aLoc(latitude = north(12.0), accuracyMeters = 5f, time = t0.plusSeconds(60 * it))) }
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(2, awaitLoaded().features?.points?.size) // 5 %: the two stops may be 10.5 m apart

            vm.releaseSlider("detection.significancePercent", 1.0) // 13.0 m
            val strict = awaitItem()
            assertEquals(1.0, strict.filters.significancePercent, 0.0)
            assertEquals(1, strict.features?.points?.size)
        }
    }

    @Test
    fun theAccuracySettingsSurviveARestartOfTheApp() = runTest {
        viewModel().apply {
            setHideInaccurate(false)
            releaseSlider("detection.accuracyLimitMeters", 100)
            releaseSlider("detection.significancePercent", 10.0)
        }

        val filters = viewModelAfterRestart().uiState.value.filters

        assertFalse(filters.hideInaccurate)
        assertEquals(100, filters.accuracyLimitMeters)
        assertEquals(10.0, filters.significancePercent, 0.0)
    }

    @Test
    fun theLegendIsShownByDefault() {
        assertTrue(viewModel().uiState.value.filters.showLegend)
    }

    @Test
    fun togglingTheLegendIsASettingThatSurvivesARestart() = runTest {
        viewModel().setShowLegend(false)

        assertEquals(false, settings.settings.value[SettingKeys.MAP_SHOW_LEGEND])
        assertFalse(viewModelAfterRestart().uiState.value.filters.showLegend)

        viewModel().setShowLegend(true)
        assertTrue(viewModelAfterRestart().uiState.value.filters.showLegend)
    }

    @Test
    fun collapsingTheLegendReachesTheStateAtOnce() = runTest {
        saveAStillPhone()
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertTrue(awaitLoaded().filters.showLegend)

            viewModel.setShowLegend(false)

            assertFalse(awaitItem().filters.showLegend)
        }
    }

    @Test
    fun aValueChangedInTheSettingsScreenReachesTheMapAtOnce() = runTest {
        saveAStillPhone()
        viewModel().uiState.test {
            assertEquals(1, awaitLoaded().features?.points?.size)

            settings.set("map.mergeStationary", false)

            assertEquals(3, awaitItem().features?.points?.size)
        }
    }

    @Test
    fun theMaxGapSettingDecidesWhetherLateLocsAreInOneBlock() = runTest {
        listOf(0L, 1L, 9L, 10L).forEach { locs.save(aLoc(time = t0.plusSeconds(60 * it))) }
        viewModel().uiState.test {
            assertEquals(4, awaitLoaded().features?.points?.size)

            settings.set("detection.maxGapMinutes", 10)

            assertEquals(1, awaitItem().features?.points?.size)
        }
    }

    @Test
    fun theEstimateMaxAgeSettingDecidesWhetherAnOlderEstimateBelongsToALoc() = runTest {
        locs.save(aLoc(time = t0))
        estimates.save(ActivityEstimate(t0.minusSeconds(3 * 60), mapOf(ActivityType.STILL to 90)))
        viewModel().uiState.test {
            assertNull(awaitLoaded().features?.points?.single()?.activity)

            settings.set("detection.estimateMaxAgeMinutes", 4)

            assertNotNull(awaitLoaded().features?.points?.single()?.activity)
        }
    }

    /** Two stops in one place, 20 minutes apart (like the phone's 17:28–17:46 and 18:04–18:10). */
    private suspend fun saveTwoStopsWithAGap() {
        repeat(4) { locs.save(aLoc(accuracyMeters = 10f, time = t0.plusSeconds(60L * it))) }
        repeat(4) { locs.save(aLoc(accuracyMeters = 10f, time = t0.plusSeconds(60L * (23 + it)))) }
    }

    @Test
    fun twoStopsInOnePlaceMergeAcrossAGapAndTheCircleUsesTheCombinedAccuracy() = runTest {
        saveTwoStopsWithAGap()

        viewModel().uiState.test {
            val point = awaitLoaded().features?.points?.single()

            assertEquals(8, point?.period?.locCount)
            // Locs at minutes 0–3 and 23–26: n_eff = 1 + 6 tanh(0.1) + tanh(2) = 2.562, so ±10 m becomes 10 / √2.562 = ±6.25 m.
            assertEquals(6.25f, point?.accuracyMeters!!, 0.05f)
        }
    }

    @Test
    fun aMovingEstimateInTheGapKeepsTheTwoStopsApart() = runTest {
        saveTwoStopsWithAGap()
        estimates.save(ActivityEstimate(t0.plusSeconds(60L * 12), mapOf(ActivityType.IN_VEHICLE to 90)))

        viewModel().uiState.test {
            assertEquals(2, awaitLoaded().features?.points?.size)
        }
    }

    @Test
    fun aHiddenInaccurateLocFarAwayInTheGapKeepsTheTwoStopsApartButIsNotShown() = runTest {
        saveTwoStopsWithAGap()
        locs.save(aLoc(latitude = 52.02, accuracyMeters = 200f, time = t0.plusSeconds(60L * 12)))

        viewModel().uiState.test {
            assertEquals(2, awaitLoaded().features?.points?.size)
        }
    }

    @Test
    fun withHidingOffAFarInaccurateLocInTheGapIsShownAndStillBlocksTheMerge() = runTest {
        saveTwoStopsWithAGap()
        locs.save(aLoc(latitude = 52.02, accuracyMeters = 200f, time = t0.plusSeconds(60L * 12)))
        settings.set("map.hideInaccurate", false)

        viewModel().uiState.test {
            assertEquals(3, awaitLoaded().features?.points?.size)
        }
    }

    private companion object {
        const val METERS_PER_DEGREE = 111_195.0
    }
}
