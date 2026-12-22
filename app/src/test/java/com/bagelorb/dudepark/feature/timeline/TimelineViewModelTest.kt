package com.bagelorb.dudepark.feature.timeline

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLabelActions
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.TrackPoint
import java.time.Duration
import java.time.Instant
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

/** [TimelineViewModel] on fake repositories and a clock that stands at 2026-03-10 15:00 UTC. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimelineViewModelTest {
    private val fixes = FakeLocationFixRepository()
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

    private val sources = TimelineSources(actions = FakeLabelActions())

    private fun viewModel() = TimelineViewModel(fixes, estimates, settings, prerequisites, clock, sources = sources)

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
        val vm = TimelineViewModel(fixes, estimates, settings, prerequisites, clock, selections, sources)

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

        assertEquals("today", settings.settings.value.string(SettingKeys.MAP_TIME_RANGE))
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
        (0L until 5L).forEach { fixes.save(aFix(time = ago(30 - it))) }

        viewModel().uiState.test {
            val marks = awaitLoaded { it.marks.isNotEmpty() }.data?.marks

            assertTrue(marks?.single()?.point is TrackPoint.Stationary)
        }
    }

    @Test
    fun withMergingSwitchedOffEveryFixIsItsOwnMark() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        (0L until 5L).forEach { fixes.save(aFix(time = ago(30 - it))) }

        viewModel().uiState.test {
            assertEquals(5, awaitLoaded { it.marks.isNotEmpty() }.data?.marks?.size)
        }
    }

    @Test
    fun hiddenInaccurateFixesAreNotMarks() = runTest {
        fixes.save(aFix(accuracyMeters = 400f, time = ago(10)))
        fixes.save(aFix(accuracyMeters = 5f, time = ago(5)))

        viewModel().uiState.test {
            val marks = awaitLoaded { it.marks.isNotEmpty() }.data?.marks

            assertEquals(listOf(ago(5).toEpochMilli()), marks?.map { it.startMillis })
        }
    }

    @Test
    fun aFixMarkTakesTheClassOfItsEstimate() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        saveEstimateAgo(10, ActivityType.IN_VEHICLE)
        fixes.save(aFix(time = ago(10).plusSeconds(30)))

        viewModel().uiState.test {
            assertEquals(ActivityClass.VEHICLE, awaitLoaded { it.marks.isNotEmpty() }.data?.marks?.single()?.activityClass)
        }
    }

    @Test
    fun theOldestDataIsTheEarlierOfTheFirstFixAndTheFirstEstimateInsideTheRange() = runTest {
        saveEstimateAgo(300)
        fixes.save(aFix(time = ago(200)))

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
}
