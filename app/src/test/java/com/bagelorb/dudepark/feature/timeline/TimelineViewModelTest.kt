package com.bagelorb.dudepark.feature.timeline

import androidx.lifecycle.viewModelScope
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Label
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeLabelRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testTrackAnalysis
import com.bagelorb.dudepark.core.testing.testViewedData
import com.bagelorb.dudepark.core.track.analyseTrack
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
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

/** [TimelineViewModel] on fake repositories and a clock that stands at 2026-03-10 15:00 UTC. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModelTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val prerequisites = FakeLocationPrerequisites()
    private val clock = TestClock(Instant.parse("2026-03-10T15:00:00Z"))
    private val now = clock.instant()
    private val hour = 3_600_000L

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val settings = testSettingsRepository()

    private fun viewModel() = testTimelineViewModel(locs, estimates, settings, prerequisites, clock)

    private fun ago(minutes: Long) = now.minusSeconds(minutes * 60)

    private suspend fun saveEstimateAgo(minutes: Long, type: ActivityType = ActivityType.STILL) =
        estimates.save(ActivityEstimate(ago(minutes), mapOf(type to 90)))

    private suspend fun ReceiveTurbine<TimelineUiState>.awaitLoaded(accept: (TimelineData) -> Boolean = { true }): TimelineUiState {
        while (true) {
            val state = awaitItem()
            if (state.data != null && accept(state.data)) return state
        }
    }

    @Test
    fun showInTimelineCentresTheViewOnTheSelectionAndAnswersTheRequest() = runTest {
        saveEstimateAgo(20 * 60)
        val selections = SelectionStore()
        val vm = testTimelineViewModel(locs, estimates, settings, prerequisites, clock, selections)

        vm.uiState.test {
            awaitLoaded { it.bars.isNotEmpty() }
            selections.select(Selection(ago(600).toEpochMilli(), ago(590).toEpochMilli(), SelectionKind.RANGE))

            selections.requestTimeline()

            var viewport = awaitItem().viewport
            while (viewport.topMillis == now.toEpochMilli()) viewport = awaitItem().viewport
            assertEquals(ago(595).toEpochMilli() + viewport.spanMillis / 2, viewport.topMillis)
            assertNull(selections.timelineRequest.value)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theStateIsNotLoadedBeforeTheLogHasBeenRead() = runTest {
        assertNull(viewModel().uiState.value.data)
    }

    @Test
    fun anEmptyLogIsLoadedWithoutBarsOrMarks() = runTest {
        viewModel().uiState.test {
            val data = awaitLoaded().data

            assertEquals(emptyList<EstimateBar>(), data?.bars)
            assertEquals(emptyList<TrackMark>(), data?.marks)
            assertNull(data?.oldestMillis)
        }
    }

    @Test
    fun estimatesInTheTimeRangeBecomeBarsAndOlderOnesDoNot() = runTest {
        saveEstimateAgo(26 * 60)
        saveEstimateAgo(60, ActivityType.IN_VEHICLE)

        viewModel().uiState.test {
            val data = awaitLoaded().data

            assertEquals(listOf(ago(60).toEpochMilli()), data?.bars?.map { it.startMillis })
        }
    }

    @Test
    fun theRangeIsTheMapsTimeRangeSetting() = runTest {
        settings.set(SettingKeys.MAP_TIME_RANGE, "last7d")
        saveEstimateAgo(3 * 24 * 60)

        viewModel().uiState.test {
            val state = awaitLoaded()

            assertEquals(TimeFilter.Last7Days, state.filter)
            assertEquals(1, state.data?.bars?.size)
        }
    }

    @Test
    fun choosingARangeWritesTheSharedSettingSoTheMapFollows() = runTest {
        viewModel().setTimeFilter(TimeFilter.Today)

        assertEquals("today", settings.settings.value[SettingKeys.MAP_TIME_RANGE])
    }

    @Test
    fun aChangedRangeReloadsTheData() = runTest {
        saveEstimateAgo(3 * 24 * 60)
        val viewModel = viewModel()
        viewModel.uiState.test {
            assertEquals(0, awaitLoaded().data?.bars?.size)

            viewModel.setTimeFilter(TimeFilter.Last7Days)

            assertEquals(1, awaitLoaded { it.bars.size == 1 }.data?.bars?.size)
        }
    }

    @Test
    fun theTrackColumnUsesTheDetectionPipelineSoAStillStretchIsOneStationaryMark() = runTest {
        (0L until 5L).forEach { locs.save(aLoc(time = ago(30 - it))) }

        viewModel().uiState.test {
            val marks = awaitLoaded { it.marks.isNotEmpty() }.data?.marks

            assertTrue(marks?.single()?.point is TrackPoint.Stationary)
        }
    }

    @Test
    fun withMergingSwitchedOffEveryLocIsItsOwnMark() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        (0L until 5L).forEach { locs.save(aLoc(time = ago(30 - it))) }

        viewModel().uiState.test {
            assertEquals(5, awaitLoaded { it.marks.isNotEmpty() }.data?.marks?.size)
        }
    }

    @Test
    fun hiddenInaccurateLocsAreNotMarks() = runTest {
        locs.save(aLoc(accuracyMeters = 400f, time = ago(10)))
        locs.save(aLoc(accuracyMeters = 5f, time = ago(5)))

        viewModel().uiState.test {
            val marks = awaitLoaded { it.marks.isNotEmpty() }.data?.marks

            assertEquals(listOf(ago(5).toEpochMilli()), marks?.map { it.startMillis })
        }
    }

    @Test
    fun aLocMarkTakesTheClassOfItsEstimate() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        saveEstimateAgo(10, ActivityType.IN_VEHICLE)
        locs.save(aLoc(time = ago(10).plusSeconds(30)))

        viewModel().uiState.test {
            assertEquals(ActivityClass.VEHICLE, awaitLoaded { it.marks.isNotEmpty() }.data?.marks?.single()?.activityClass)
        }
    }

    @Test
    fun theOldestDataIsTheEarlierOfTheFirstLocAndTheFirstEstimateInsideTheRange() = runTest {
        saveEstimateAgo(300)
        locs.save(aLoc(time = ago(200)))

        viewModel().uiState.test {
            assertEquals(ago(300).toEpochMilli(), awaitLoaded { it.oldestMillis != null }.data?.oldestMillis)
        }
    }

    @Test
    fun anEstimateJustBeforeTheRangeStartCountsFromTheStartOfTheRange() = runTest {
        // Today starts at 00:00; the estimate at 23:59:30 the day before is still valid then, so the data starts at 00:00, not at 23:59:30.
        estimates.save(ActivityEstimate(Instant.parse("2026-03-09T23:59:30Z"), mapOf(ActivityType.STILL to 90)))
        saveEstimateAgo(60)
        settings.set(SettingKeys.MAP_TIME_RANGE, "today")

        viewModel().uiState.test {
            assertEquals(Instant.parse("2026-03-10T00:00:00Z").toEpochMilli(), awaitLoaded { it.oldestMillis != null }.data?.oldestMillis)
        }
    }

    @Test
    fun theViewStartsAtNowWithTwoHoursOnScreen() = runTest {
        viewModel().uiState.test {
            assertEquals(TimelineViewport(now.toEpochMilli(), 2 * hour), awaitLoaded().viewport)
        }
    }

    @Test
    fun scrollingMovesTheViewportAndStopsAtTheOldestData() = runTest {
        saveEstimateAgo(5 * 60)
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitLoaded { it.oldestMillis != null }

            viewModel.scrollBy(-100_000f, heightPx = 720f)

            assertEquals(ago(5 * 60).toEpochMilli() + 2 * hour, awaitLoaded().viewport.topMillis)
        }
    }

    @Test
    fun zoomAndScrollSurviveTheScreenLeavingAndComingBack() = runTest {
        saveEstimateAgo(5 * 60)
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitLoaded { it.oldestMillis != null }
            viewModel.zoomBy(2f, focalY = 0f, heightPx = 720f)
            viewModel.scrollBy(-360f, heightPx = 720f)
            cancelAndIgnoreRemainingEvents()
        }

        viewModel.uiState.test {
            val viewport = awaitLoaded().viewport

            assertEquals(hour, viewport.spanMillis)
            assertEquals(now.toEpochMilli() - hour / 2, viewport.topMillis)
        }
    }

    @Test
    fun aViewportAtNowFollowsTheClockWhenNewDataArrives() = runTest {
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitLoaded()

            clock.advance(Duration.ofMinutes(10))
            saveEstimateAgo(0)

            assertEquals(clock.millis(), awaitLoaded { it.bars.isNotEmpty() }.viewport.topMillis)
        }
    }

    @Test
    fun aViewportScrolledIntoThePastStaysWhereItIsWhenNewDataArrives() = runTest {
        saveEstimateAgo(5 * 60)
        val viewModel = viewModel()
        viewModel.uiState.test {
            awaitLoaded { it.oldestMillis != null }
            viewModel.scrollBy(-360f, heightPx = 720f)
            val scrolled = awaitLoaded().viewport

            clock.advance(Duration.ofMinutes(10))
            saveEstimateAgo(0)

            assertEquals(scrolled, awaitLoaded { it.bars.size == 2 }.viewport)
        }
    }

    @Test
    fun theActivityPermissionIsPartOfTheState() = runTest {
        prerequisites.activityRecognition = false

        viewModel().uiState.test {
            assertFalse(awaitLoaded().activityPermissionGranted)
        }
    }

    @Test
    fun theStateCarriesTheEstimateMaxAgeForTheBarsAndSummary() = runTest {
        viewModel().uiState.test {
            assertNotNull(awaitLoaded().data?.estimateMaxAge)
        }
    }

    @Test
    fun labellingDoesNotMoveNow() = runTest {
        val labels = FakeLabelRepository()
        saveEstimateAgo(5)
        val viewModel = testTimelineViewModel(locs, estimates, settings, prerequisites, clock, labels = labels)
        viewModel.uiState.test {
            val before = awaitLoaded { it.bars.isNotEmpty() }.viewport

            clock.advance(Duration.ofMinutes(10))
            labels.add(Label(1, ago(60).toEpochMilli(), ago(30).toEpochMilli(), LabelClass.VEHICLE, null, 0, 0))

            var state = awaitItem()
            while (state.labels.isEmpty()) state = awaitItem()
            assertEquals(before, state.viewport)
        }
    }

    @Test
    fun theRangeChipChangesTogetherWithItsData() = runTest {
        val release = CountDownLatch(1)
        saveEstimateAgo(5)
        settings.update(TimeFilter.All.toSettingValues())
        val analysis = testTrackAnalysis(testViewedData(locs, estimates, settings), clock, CoroutineScope(SupervisorJob() + Dispatchers.Default)) { log, tuning, check ->
            if (log.time == TimeFilter.Today) release.await(5, TimeUnit.SECONDS)
            analyseTrack(log, tuning, check)
        }
        val viewModel = TimelineViewModel(
            analysis, settings, prerequisites, clock, SelectionStore(), FakeLabelActions(), flowOf(false), Dispatchers.Unconfined,
        )
        viewModel.uiState.test {
            assertEquals(TimeFilter.All, awaitLoaded().filter)

            viewModel.setTimeFilter(TimeFilter.Today)
            Thread.sleep(200)

            expectNoEvents()
            assertEquals(TimeFilter.All, viewModel.uiState.value.filter)
            release.countDown()
            var state = awaitItem()
            while (state.filter != TimeFilter.Today) state = awaitItem()
            assertEquals(TimeFilter.Today, state.filter)
            assertNotNull(state.data?.window?.fromMillis)
            viewModel.viewModelScope.cancel()
        }
    }
}
