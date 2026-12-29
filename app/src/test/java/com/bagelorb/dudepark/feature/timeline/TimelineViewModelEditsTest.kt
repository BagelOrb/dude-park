package com.bagelorb.dudepark.feature.timeline

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapFocus
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/** Selecting and navigating on the Timeline, on fake logs. The clock is at 15:00 UTC. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class TimelineViewModelEditsTest {
    private val clock = TestClock(Instant.parse("2026-03-10T15:00:00Z"))
    private val now = clock.instant()
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository()
    private val selections = SelectionStore()
    private val hour = 3_600_000L

    /** The top of six hours with now, 15:00, three quarters down. */
    private val topAroundNow = Instant.parse("2026-03-10T10:30:00Z").toEpochMilli()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        settings.update(TimeFilter.All.toSettingValues())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(readOnly: Flow<Boolean> = flowOf(false)) =
        testTimelineViewModel(locs, estimates, settings, FakeLocationPrerequisites(), clock, selections, readOnly)

    private fun ago(minutes: Long) = now.minusSeconds(minutes * 60).toEpochMilli()

    private fun range(from: Long, to: Long) = Selection(from, to, SelectionKind.RANGE)

    private suspend fun ReceiveTurbine<TimelineUiState>.awaitState(accept: (TimelineUiState) -> Boolean): TimelineUiState {
        while (true) {
            val state = awaitItem()
            if (state.data != null && accept(state)) return state
        }
    }

    @Test
    fun theSheetOffersNothingToEditWhileViewingAnExport() = runTest {
        val vm = viewModel(readOnly = flowOf(true))

        vm.uiState.test {
            val state = awaitState { it.readOnly }

            assertFalse(vm.actionsFor(state, range(ago(60), ago(30))).editable)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theSelectionIsSharedWithTheMapBothWays() = runTest {
        val vm = viewModel()

        vm.uiState.test {
            awaitState { true }
            vm.select(range(ago(60), ago(30)))
            assertEquals(range(ago(60), ago(30)), awaitState { it.selection != null }.selection)

            vm.movePlayhead(ago(45))
            vm.showOnMap()
            val request = selections.mapRequest.value as MapRequest.ShowSelection
            assertEquals(range(ago(60), ago(30)), request.selection)
            assertEquals(ago(45), request.playheadMillis)
            assertEquals(range(ago(60), ago(30)), selections.selection.value)

            // As the Map selects: straight into the shared store.
            selections.select(range(ago(20), ago(10)))
            assertEquals(range(ago(20), ago(10)), awaitState { it.selection?.startMillis == ago(20) }.selection)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aPlaceToShowOnTheMapIsAskedFor() {
        val focus = MapFocus(52.0, 5.0, java.time.Instant.ofEpochMilli(ago(60)))

        viewModel().showOnMap(focus)

        assertSame(focus, (selections.mapRequest.value as MapRequest.Place).focus)
    }

    @Test
    fun aDaySummaryFollowsTheDayAtTheTopAndTheDayButtonsMoveIt() = runTest {
        locs.save(aLoc(time = now.minus(Duration.ofDays(3))))
        locs.save(aLoc(time = now))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(LocalDate.of(2026, 3, 10), awaitState { it.day != null && it.data?.oldestMillis != null }.day?.date)

            vm.previousDay()
            val yesterday = awaitState { it.day?.date == LocalDate.of(2026, 3, 9) }
            assertEquals(Instant.parse("2026-03-09T00:00:00Z").toEpochMilli(), yesterday.viewport.topMillis)

            vm.nextDay()
            assertEquals(Instant.parse("2026-03-10T00:00:00Z").toEpochMilli(), awaitState { it.day?.date == LocalDate.of(2026, 3, 10) }.viewport.topMillis)

            vm.goToDay(LocalDate.of(2026, 3, 8))
            assertEquals(Instant.parse("2026-03-08T00:00:00Z").toEpochMilli(), awaitState { it.day?.date == LocalDate.of(2026, 3, 8) }.viewport.topMillis)

            vm.goToNow()
            assertEquals(topAroundNow, awaitState { it.day?.date == LocalDate.of(2026, 3, 10) }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aZoomChipSetsTheSpanAndKeepsNowOnScreen() = runTest {
        locs.save(aLoc(time = now.minus(Duration.ofDays(3))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            vm.setSpan(hour)

            // It keeps following now.
            assertEquals(TimelineViewport(now.toEpochMilli() - 45 * 60_000, hour), awaitState { it.viewport.spanMillis == hour }.viewport)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun zoomingToASelectionLongerThanADayShowsWhereItStarts() = runTest {
        locs.save(aLoc(time = now.minus(Duration.ofDays(4))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            vm.select(range(ago(72 * 60), ago(24 * 60)))
            vm.zoomToSelection()

            val viewport = awaitState { it.viewport.spanMillis == 24 * hour }.viewport
            assertTrue(ago(72 * 60) in viewport.topMillis..viewport.topMillis + 2 * hour)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theSpeedsComeFromTheRecordedLocs() = runTest {
        locs.save(aLoc(time = now.minusSeconds(3600)))
        locs.save(aLoc(time = now.minusSeconds(60)).copy(speedMetersPerSecond = 4f))
        val vm = viewModel()

        vm.uiState.test {
            val data = awaitState { it.data?.speeds?.isNotEmpty() == true }.data!!

            assertEquals(listOf(SpeedPoint(ago(1), 4f)), data.speeds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aPlayheadMoveOrSelectionAfterTheClockAdvancedDoesNotMoveTheView() = runTest {
        locs.save(aLoc(time = now.minus(Duration.ofDays(1))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            clock.advance(Duration.ofMinutes(20))

            vm.movePlayhead(ago(30))
            assertEquals(topAroundNow, awaitState { it.playheadMillis != null }.viewport.topMillis)
            vm.select(range(ago(60), ago(30)))
            assertEquals(topAroundNow, awaitState { it.selection != null }.viewport.topMillis)

            vm.tick()
            assertEquals(topAroundNow + 20 * 60_000, awaitState { it.viewport.topMillis != topAroundNow }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theViewStandsStillForTheDurationOfAGesture() = runTest {
        locs.save(aLoc(time = now.minus(Duration.ofDays(1))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            vm.setGesture(true)
            clock.advance(Duration.ofMinutes(20))

            vm.tick()
            locs.save(aLoc(time = clock.instant()))
            assertEquals(topAroundNow, awaitState { it.data?.speeds != null && it.data.points.size == 2 }.viewport.topMillis)

            vm.setGesture(false)
            vm.tick()
            assertEquals(topAroundNow + 20 * 60_000, awaitState { it.viewport.topMillis != topAroundNow }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun previousDayReachesAFirstDayWhoseDataStartsLateAtEveryZoom() = runTest {
        locs.save(aLoc(time = Instant.parse("2026-03-09T23:00:00Z")))
        locs.save(aLoc(time = now))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            listOf(2 * hour, 24 * hour).forEach { span ->
                vm.goToNow()
                vm.setSpan(span)
                vm.previousDay()
                val shown = awaitState { it.viewport.spanMillis == span && it.day?.date == LocalDate.of(2026, 3, 9) }
                assertEquals(Instant.parse("2026-03-09T00:00:00Z").toEpochMilli(), shown.viewport.topMillis)
            }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
