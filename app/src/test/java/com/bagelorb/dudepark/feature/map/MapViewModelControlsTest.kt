package com.bagelorb.dudepark.feature.map

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.InMemorySettingsStore
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/** The dashboard controls of [MapViewModel]: layers, tuning, playhead, selection, follow and navigation. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelControlsTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val marks = FakeParkingMarkRepository()
    private val selections = SelectionStore()
    private val readOnly = MutableStateFlow(false)
    private val tracking = MutableStateFlow(false)
    private val store = InMemorySettingsStore()
    private val settings = testSettingsRepository(store)
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")
    private val t0Millis = t0.toEpochMilli()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(repository: com.bagelorb.dudepark.core.settings.SettingsAccess = settings) = testMapViewModel(
        locs, estimates, repository, clock,
        parkingMarks = marks, selections = selections, readOnly = readOnly, isTracking = tracking,
    )

    private suspend fun ReceiveTurbine<MapUiState>.awaitLoaded(accept: (MapUiState) -> Boolean = { true }): MapUiState {
        while (true) {
            val state = awaitItem()
            if (state.features != null && accept(state)) return state
        }
    }

    /** Locs at t0, +60 s and +9 min, far apart, so they don't merge; the last piece is a gap at the default 5 minutes. */
    private suspend fun saveAWalkAndAGap() {
        locs.save(aLoc(latitude = 52.00, time = t0))
        locs.save(aLoc(latitude = 52.01, time = t0.plusSeconds(60)))
        locs.save(aLoc(latitude = 52.02, time = t0.plusSeconds(540)))
        estimates.save(ActivityEstimate(t0, mapOf(ActivityType.STILL to 90)))
        estimates.save(ActivityEstimate(t0.plusSeconds(60), mapOf(ActivityType.IN_VEHICLE to 90)))
    }

    @Test
    fun allLayersAreOnByDefaultAndATogglesIsAStoredSetting() = runTest {
        viewModel().uiState.test {
            assertEquals(MapLayers(MapLayer.entries.toSet()), awaitLoaded().layers)
        }

        viewModel().setLayer(MapLayer.PARKING, false)
        viewModel().setLayer(MapLayer.SEGMENTS, false)

        assertFalse(settings.settings.value[SettingKeys.MAP_SHOW_PARKING])
        assertFalse(settings.settings.value[SettingKeys.MAP_SHOW_SEGMENTS])
        val restarted = testMapViewModel(locs, estimates, testSettingsRepository(store), clock)
        restarted.uiState.test {
            val layers = awaitLoaded().layers
            assertEquals(false to true, (MapLayer.PARKING in layers) to (MapLayer.DETECTION in layers))
        }
    }

    @Test
    fun theStateCarriesTheParkingMarks() = runTest {
        saveAWalkAndAGap()
        marks.add(t0Millis, LatLon(52.0, 5.0), null)

        viewModel().uiState.test {
            assertEquals(1, awaitLoaded().parkingMarks.size)
        }
    }

    @Test
    fun resetDetectionRestoresEveryDetectionSettingAndNothingElse() = runTest {
        val vm = viewModel()
        vm.releaseSlider("detection.maxGapMinutes", 10)
        vm.releaseSlider("detection.significancePercent", 1.0)
        vm.setMergeStationary(false)

        vm.resetDetection()

        assertTrue(settings.settings.value.changed().keys == setOf("map.mergeStationary"))
    }

    @Test
    fun theSelectionAndThePlayheadLiveInTheSharedStore() = runTest {
        val vm = viewModel()
        val selection = Selection(1, 2, SelectionKind.RANGE)

        vm.select(selection)
        vm.movePlayhead(5)

        assertEquals(selection, selections.selection.value)
        assertEquals(selection, vm.controls.value.selection)
        assertEquals(5L, vm.controls.value.playheadMillis)

        vm.clearSelection()
        assertNull(vm.controls.value.selection)
    }

    @Test
    fun playingAdvancesThePlayheadUntilTheEndAndDraggingPauses() = runTest {
        val vm = viewModel()
        vm.setSpeed(PlaybackSpeed.MINUTE)

        vm.togglePlay(0L, 100_000L) // the playhead is at the end by default, so playing starts over
        assertEquals(0L, vm.controls.value.playheadMillis)
        assertTrue(vm.controls.value.playing)

        vm.advance(1_000, endMillis = 100_000)
        assertEquals(60_000L, vm.controls.value.playheadMillis)

        vm.movePlayhead(10_000)
        assertFalse(vm.controls.value.playing)

        vm.togglePlay(0L, 100_000L)
        vm.advance(5_000, endMillis = 100_000)
        assertEquals(100_000L, vm.controls.value.playheadMillis)
        assertFalse(vm.controls.value.playing)
    }

    @Test
    fun theCameraFollowsWhileTrackingUntilTheUserPans() = runTest {
        saveAWalkAndAGap()
        val vm = viewModel()
        assertTrue(vm.controls.value.following)

        vm.onUserPan()
        assertFalse(vm.controls.value.following)

        vm.follow()
        assertTrue(vm.controls.value.following)

        tracking.value = true
        vm.uiState.test {
            val state = awaitLoaded()
            assertTrue(state.tracking)
            assertEquals(GeoPoint(52.02, 5.0), state.newestLoc)
        }
    }

    @Test
    fun navigationMovesThePlayheadToTheNextAndPreviousStop() = runTest {
        repeat(3) { locs.save(aLoc(time = t0.plusSeconds(60L * it))) } // a stop at t0
        repeat(3) { locs.save(aLoc(latitude = 52.5, time = t0.plusSeconds(600 + 60L * it))) } // and one at +10 min
        estimates.save(ActivityEstimate(t0.plusSeconds(600), mapOf(ActivityType.STILL to 90)))
        settings.set(SettingKeys.MIN_STOP_LOCS, 3) // the stops have 3 locs: the navigation is under test
        val vm = viewModel()

        vm.uiState.test {
            awaitLoaded()
            vm.movePlayhead(t0Millis)

            assertTrue(vm.navigate(forward = true))
            assertEquals(t0Millis + 600_000, vm.controls.value.playheadMillis)
            assertFalse(vm.navigate(forward = true))
            assertTrue(vm.navigate(forward = false))
            assertEquals(t0Millis, vm.controls.value.playheadMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun inspectingALocShowsItsNeighbours() = runTest {
        saveAWalkAndAGap()
        val vm = viewModel()

        vm.uiState.test {
            val point = awaitLoaded().features!!.points[1]

            val inspection = vm.inspect(point)!!

            assertEquals(52.01, inspection.loc.latitude, 0.0)
            assertEquals(java.time.Duration.ofSeconds(60), inspection.sincePrevious)
            assertEquals(java.time.Duration.ofSeconds(480), inspection.untilNext)
        }
    }

    @Test
    fun aMarkOrLayerChangeRebuildsNoFeatures() = runTest {
        saveAWalkAndAGap()
        val vm = viewModel()

        vm.uiState.test {
            val first = awaitLoaded().features

            vm.setLayer(MapLayer.PARKING, false)
            assertSame(first, awaitLoaded { MapLayer.PARKING !in it.layers }.features)
            marks.add(t0Millis, LatLon(52.0, 5.0), null)
            assertSame(first, awaitLoaded { it.parkingMarks.isNotEmpty() }.features)
        }
    }

    @Test
    fun anOpenExportMakesTheStateReadOnly() = runTest {
        readOnly.value = true

        viewModel().uiState.test {
            assertTrue(awaitLoaded().readOnly)
        }
    }

    @Test
    fun aCameraRequestWaitsForTheFeaturesOfTheCurrentTimeRange() {
        val settings = testSettingsRepository()
        val vm = testMapViewModel(FakeLocRepository(), FakeActivityEstimateRepository(), settings, Clock.systemDefaultZone(), compute = Dispatchers.Default)
        val stale = vm.uiState.value.copy(window = MapWindowKey(com.bagelorb.dudepark.core.model.TimeFilter.Last24Hours, null))

        assertTrue(vm.showsCurrentRange(stale))
        vm.setTimeFilter(com.bagelorb.dudepark.core.model.TimeFilter.All)

        assertFalse(vm.showsCurrentRange(stale))
    }
}
