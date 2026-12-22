package com.bagelorb.dudepark.feature.timeline

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.data.RoomLabelRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.labels.EditKind
import com.bagelorb.dudepark.core.labels.EditOutcome
import com.bagelorb.dudepark.core.labels.LabelActions
import com.bagelorb.dudepark.core.labels.LabelEditor
import com.bagelorb.dudepark.core.labels.Selection
import com.bagelorb.dudepark.core.labels.SelectionKind
import com.bagelorb.dudepark.core.labels.SelectionStore
import com.bagelorb.dudepark.core.model.LabelClass
import com.bagelorb.dudepark.core.settings.TimeFilter
import com.bagelorb.dudepark.core.settings.toSettingValues
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocationFixRepository
import com.bagelorb.dudepark.core.testing.FakeLocationPrerequisites
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.aFix
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.labels.Stretch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Selecting, editing and navigating on the Timeline, on the real label editor and an in-memory database. The clock is at 15:00 UTC. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class TimelineViewModelEditsTest {
    private val clock = TestClock(Instant.parse("2026-03-10T15:00:00Z"))
    private val now = clock.instant()
    private val fixes = FakeLocationFixRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository()
    private val selections = SelectionStore()
    private val hour = 3_600_000L
    private lateinit var database: DudeParkDatabase
    private lateinit var sources: TimelineSources

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), DudeParkDatabase::class.java).allowMainThreadQueries().build()
        val editor = LabelEditor(database, clock) { Duration.ofMinutes(5) }
        val actions = LabelActions(editor, RoomParkingMarkRepository(database.parkingMarkDao(), clock))
        sources = TimelineSources(labels = RoomLabelRepository(database.labelDao()), actions = actions)
        settings.update(TimeFilter.All.toSettingValues())
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    private fun viewModel(with: TimelineSources = sources) =
        TimelineViewModel(fixes, estimates, settings, FakeLocationPrerequisites(), clock, selections, with)

    private fun ago(minutes: Long) = now.minusSeconds(minutes * 60).toEpochMilli()

    private fun range(from: Long, to: Long) = Selection(from, to, SelectionKind.RANGE)

    private suspend fun labels() = database.labelDao().getAll().sortedBy { it.startMillis }

    private suspend fun ReceiveTurbine<TimelineUiState>.awaitState(accept: (TimelineUiState) -> Boolean): TimelineUiState {
        while (true) {
            val state = awaitItem()
            if (state.data != null && accept(state)) return state
        }
    }

    @Test
    fun assigningTheSelectionShowsTheLabelAndTheSheetOffersSplit() = runTest {
        val vm = viewModel()

        vm.uiState.test {
            awaitState { true }
            vm.select(range(ago(60), ago(30)))
            vm.assign(LabelClass.VEHICLE, "bus")
            val state = awaitState { it.labels.isNotEmpty() }

            assertEquals("bus", state.labels.single().note)
            vm.movePlayhead(ago(45))
            val actions = vm.actionsFor(awaitState { it.playheadMillis != null }, range(ago(60), ago(30)))
            assertEquals(ago(45), actions.splitAtMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun resizingAndMovingABoundaryGoThroughTheEditorAndReportThemselves() = runTest {
        val vm = viewModel()
        vm.select(range(ago(60), ago(30)))

        vm.edits.test {
            vm.assign(LabelClass.VEHICLE, null)
            awaitItem()
            vm.split(labels().single().id, ago(45))
            awaitItem()
            val (first, second) = labels()

            vm.moveBoundary(first.toModel(), second.toModel(), ago(40))
            assertEquals(EditKind.MOVED, (awaitItem() as EditOutcome.Edited).kind)
            assertEquals(listOf(ago(40), ago(30)), labels().map { it.endMillis })

            vm.resize(labels().last().toModel(), ago(40), ago(20))
            assertEquals(EditKind.RESIZED, (awaitItem() as EditOutcome.Edited).kind)
            assertEquals(ago(20), labels().last().endMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theSheetOffersNothingToEditWhileViewingAnExport() = runTest {
        val vm = viewModel(TimelineSources(labels = sources.labels, readOnly = flowOf(true), actions = sources.actions))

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

            vm.showOnMap()
            assertTrue(selections.mapRequest.value)
            assertEquals(range(ago(60), ago(30)), selections.selection.value)

            // As the Map selects: straight into the shared store.
            selections.select(range(ago(20), ago(10)))
            assertEquals(range(ago(20), ago(10)), awaitState { it.selection?.startMillis == ago(20) }.selection)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aDaySummaryFollowsTheDayAtTheTopAndTheDayButtonsMoveIt() = runTest {
        fixes.save(aFix(time = now.minus(Duration.ofDays(3))))
        fixes.save(aFix(time = now))
        val vm = viewModel()

        vm.uiState.test {
            assertEquals(LocalDate.of(2026, 3, 10), awaitState { it.day != null && it.data?.oldestMillis != null }.day?.date)

            vm.previousDay()
            val yesterday = awaitState { it.day?.date == LocalDate.of(2026, 3, 9) }
            assertEquals(Instant.parse("2026-03-10T00:00:00Z").toEpochMilli(), yesterday.viewport.topMillis)

            vm.nextDay()
            assertEquals(now.toEpochMilli(), awaitState { it.day?.date == LocalDate.of(2026, 3, 10) }.viewport.topMillis)

            vm.goToDay(LocalDate.of(2026, 3, 8))
            assertEquals(Instant.parse("2026-03-09T00:00:00Z").toEpochMilli(), awaitState { it.day?.date == LocalDate.of(2026, 3, 8) }.viewport.topMillis)

            vm.goToNow()
            assertEquals(now.toEpochMilli(), awaitState { it.day?.date == LocalDate.of(2026, 3, 10) }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aZoomChipSetsTheSpan() = runTest {
        fixes.save(aFix(time = now.minus(Duration.ofDays(3))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            vm.setSpan(6 * hour)

            assertEquals(6 * hour, awaitState { it.viewport.spanMillis == 6 * hour }.viewport.spanMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theArrowsJumpBetweenDisagreements() = runTest {
        // Google says walking around both locs, but the labels say vehicle.
        listOf(200L, 199L, 100L, 99L).forEach {
            fixes.save(aFix(time = Instant.ofEpochMilli(ago(it))))
            estimates.save(com.bagelorb.dudepark.core.model.ActivityEstimate(Instant.ofEpochMilli(ago(it)), mapOf(com.bagelorb.dudepark.core.model.ActivityType.WALKING to 90)))
        }
        val vm = viewModel()
        vm.select(range(ago(210), ago(90)))
        vm.assign(LabelClass.VEHICLE, null)
        vm.clearSelection()

        vm.uiState.test {
            val loaded = awaitState { it.disagreements.size >= 2 }
            val starts = loaded.disagreements.map { it.startMillis }

            vm.jumpToDisagreement(older = true)
            assertEquals(starts.last(), awaitState { it.playheadMillis != null }.playheadMillis)
            vm.jumpToDisagreement(older = true)
            assertEquals(starts[starts.size - 2], awaitState { it.playheadMillis != starts.last() }.playheadMillis)
            vm.jumpToDisagreement(older = false)
            assertEquals(starts.last(), awaitState { it.playheadMillis == starts.last() }.playheadMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theSpeedAndGapsComeFromTheRecordedLocs() = runTest {
        fixes.save(aFix(time = now.minusSeconds(3600)))
        fixes.save(aFix(time = now.minusSeconds(60)).copy(speedMetersPerSecond = 4f))
        val vm = viewModel()

        vm.uiState.test {
            val data = awaitState { it.data?.speeds?.isNotEmpty() == true }.data!!

            assertEquals(4f, data.maxSpeed)
            assertEquals(listOf(Stretch(ago(60), ago(1))), data.gaps)
            assertEquals(listOf(SpeedPoint(ago(1), 4f)), data.speeds)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun aPlayheadMoveOrSelectionAfterTheClockAdvancedDoesNotMoveTheView() = runTest {
        fixes.save(aFix(time = now.minus(Duration.ofDays(1))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            clock.advance(Duration.ofMinutes(20))

            vm.movePlayhead(ago(30))
            assertEquals(now.toEpochMilli(), awaitState { it.playheadMillis != null }.viewport.topMillis)
            vm.select(range(ago(60), ago(30)))
            assertEquals(now.toEpochMilli(), awaitState { it.selection != null }.viewport.topMillis)

            vm.tick()
            assertEquals(clock.millis(), awaitState { it.viewport.topMillis != now.toEpochMilli() }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theViewStandsStillForTheDurationOfAGesture() = runTest {
        fixes.save(aFix(time = now.minus(Duration.ofDays(1))))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            vm.setGesture(true)
            clock.advance(Duration.ofMinutes(20))

            vm.tick()
            fixes.save(aFix(time = clock.instant()))
            assertEquals(now.toEpochMilli(), awaitState { it.data?.speeds != null && it.data.points.size == 2 }.viewport.topMillis)

            vm.setGesture(false)
            vm.tick()
            assertEquals(clock.millis(), awaitState { it.viewport.topMillis != now.toEpochMilli() }.viewport.topMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun previousDayReachesAFirstDayWhoseDataStartsLateAtEveryZoom() = runTest {
        fixes.save(aFix(time = Instant.parse("2026-03-09T23:00:00Z")))
        fixes.save(aFix(time = now))
        val vm = viewModel()

        vm.uiState.test {
            awaitState { it.data?.oldestMillis != null }
            listOf(2 * hour, 24 * hour).forEach { span ->
                vm.goToNow()
                vm.setSpan(span)
                vm.previousDay()
                val shown = awaitState { it.viewport.spanMillis == span && it.day?.date == LocalDate.of(2026, 3, 9) }
                assertEquals(Instant.parse("2026-03-10T00:00:00Z").toEpochMilli(), shown.viewport.topMillis)
            }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun resizingTheSelectedLabelKeepsItSelected() = runTest {
        val vm = viewModel()
        vm.select(range(ago(60), ago(30)))

        vm.edits.test {
            vm.assign(LabelClass.VEHICLE, null)
            awaitItem()

            vm.resize(labels().single().toModel(), ago(40), ago(30))
            awaitItem()

            assertEquals(range(ago(40), ago(30)), selections.selection.value)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
