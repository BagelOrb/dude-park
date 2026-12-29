package com.bagelorb.dudepark.feature.map

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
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
import org.junit.experimental.categories.Category

/** The time filter of [MapViewModel], on fake repositories and a fixed clock (UTC, 2026-03-10 15:00). */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelTimeFilterTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val now = Instant.parse("2026-03-10T15:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val store = InMemorySettingsStore()

    /** A view model on a settings repository that reads and writes [store]: a new one is the app after a restart. */
    private fun viewModel() = testMapViewModel(locs, estimates, testSettingsRepository(store), clock)

    /** For the tests with a stop of 3 or 4 locs, whose subject is the time window, not the fewest locs of a stop. */
    private fun allowShortStops() = testSettingsRepository(store).set(SettingKeys.MIN_STOP_LOCS, 3)

    private suspend fun saveLocAgo(ago: Duration, latitude: Double = 52.0) = locs.save(aLoc(latitude = latitude, time = now - ago))

    private suspend fun ReceiveTurbine<MapUiState>.awaitLoaded(accept: (MapUiState) -> Boolean = { true }): MapUiState {
        while (true) {
            val state = awaitItem()
            if (state.features != null && accept(state)) return state
        }
    }

    @Test
    fun theDefaultIsLast24Hours() = runTest {
        saveLocAgo(Duration.ofHours(25), latitude = 1.0)
        saveLocAgo(Duration.ofHours(23), latitude = 2.0)

        viewModel().uiState.test {
            val state = awaitLoaded()

            assertEquals(TimeFilter.Last24Hours, state.filters.time)
            assertEquals(listOf(2.0), state.features?.points?.map { it.position.latitude })
        }
    }

    @Test
    fun choosingARangeQueriesTheNewWindow() = runTest {
        saveLocAgo(Duration.ofDays(3), latitude = 1.0)
        saveLocAgo(Duration.ofHours(1), latitude = 2.0)
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(1, awaitLoaded().features?.points?.size)

            vm.setTimeFilter(TimeFilter.All)

            assertEquals(2, awaitLoaded { it.filters.time == TimeFilter.All }.features?.points?.size)
        }
    }

    @Test
    fun theFeaturesOfAStateBelongToItsOwnTimeFilter() = runTest {
        saveLocAgo(Duration.ofDays(3), latitude = 1.0)
        saveLocAgo(Duration.ofHours(1), latitude = 2.0)
        val vm = viewModel()

        vm.uiState.test {
            awaitLoaded()
            vm.setTimeFilter(TimeFilter.All)

            // The camera refit relies on this: no state may pair the new filter with the previous window's features.
            assertEquals(2, awaitLoaded { it.filters.time == TimeFilter.All }.features?.points?.size)
        }
    }

    @Test
    fun aCustomRangeShowsOnlyThoseWholeDays() = runTest {
        saveLocAgo(Duration.ofDays(6), latitude = 1.0) // 2026-03-04 15:00
        saveLocAgo(Duration.ofDays(5), latitude = 2.0) // 2026-03-05 15:00
        saveLocAgo(Duration.ofDays(4), latitude = 3.0) // 2026-03-06 15:00
        val vm = viewModel()

        vm.uiState.test {
            awaitLoaded()
            vm.setTimeFilter(TimeFilter.Custom(LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 5)))

            val state = awaitLoaded { it.filters.time is TimeFilter.Custom }
            assertEquals(listOf(2.0), state.features?.points?.map { it.position.latitude })
        }
    }

    @Test
    fun aPresetChoiceSurvivesARestartOfTheApp() = runTest {
        viewModel().setTimeFilter(TimeFilter.Last7Days)

        assertEquals(TimeFilter.Last7Days, viewModel().uiState.value.filters.time)
    }

    @Test
    fun aCustomChoiceSurvivesARestartOfTheApp() = runTest {
        val custom = TimeFilter.Custom(LocalDate.of(2026, 3, 3), LocalDate.of(2026, 3, 5))
        viewModel().setTimeFilter(custom)

        assertEquals(custom, viewModel().uiState.value.filters.time)
        assertEquals("""{"version":3,"values":{"map.customFirstDay":"2026-03-03","map.customLastDay":"2026-03-05","map.timeRange":"custom"}}""", store.text)
    }

    @Test
    fun mergingStationaryPeriodsStillAppliesInsideTheWindow() = runTest {
        allowShortStops()
        repeat(3) { saveLocAgo(Duration.ofHours(2).minusMinutes(it.toLong())) }

        viewModel().uiState.test {
            val point = awaitLoaded().features?.points?.single()

            assertEquals(3, point?.period?.locCount)
        }
    }

    @Test
    fun aStationaryPeriodCrossingTheWindowStartIsCutAtTheStart() = runTest {
        allowShortStops()
        // Locs a minute apart from 24 h 1 min ago on, one place: only those from 24 h ago are inside the window.
        listOf(25L, 24L, 23L, 22L, 21L).forEach { saveLocAgo(Duration.ofHours(24).plusMinutes(it - 24)) }

        viewModel().uiState.test {
            val point = awaitLoaded().features?.points?.single()

            assertEquals(4, point?.period?.locCount)
        }
    }

    @Test
    fun anEmptyRangeOfANonEmptyLogIsNotAnEmptyLog() = runTest {
        saveLocAgo(Duration.ofDays(3))

        viewModel().uiState.test {
            val state = awaitLoaded()

            assertEquals(emptyList<MapPoint>(), state.features?.points)
            assertFalse(state.logIsEmpty)
        }
    }

    @Test
    fun anEmptyLogIsReported() = runTest {
        viewModel().uiState.test {
            assertTrue(awaitLoaded().logIsEmpty)
        }
    }
}
