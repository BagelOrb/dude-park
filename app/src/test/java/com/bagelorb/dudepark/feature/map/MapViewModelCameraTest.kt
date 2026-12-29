package com.bagelorb.dudepark.feature.map

import app.cash.turbine.test
import com.bagelorb.dudepark.core.datasource.Current
import com.bagelorb.dudepark.core.datasource.ViewedData
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.Selection
import com.bagelorb.dudepark.core.selection.SelectionKind
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeMarkerActions
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.testing.testTrackAnalysis
import com.bagelorb.dudepark.core.testing.testViewedData
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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

/** What the camera gets from [MapViewModel], and what a move it has made changes there. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelCameraTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val settings = testSettingsRepository()
    private val selections = SelectionStore()
    private val tracking = MutableStateFlow(false)
    private val clock = Clock.fixed(Instant.parse("2026-01-01T12:00:00Z"), ZoneOffset.UTC)
    private val t0 = Instant.parse("2026-01-01T10:00:00Z")
    private val t0Millis = t0.toEpochMilli()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = testMapViewModel(locs, estimates, settings, clock, selections = selections, isTracking = tracking)

    private fun taken(request: MapRequest) = CameraStep(emptyList(), handled = request, taken = true)

    @Test
    fun aTakenRequestStopsFollowAndPlaybackBeforeItIsCleared() = runTest {
        val vm = viewModel()
        vm.togglePlay(0, 1_000)
        vm.follow()
        val request = MapRequest.ShowPlayhead(5)
        selections.requestMap(request)
        val seen = mutableListOf<MapControls>()
        val collector = launch(UnconfinedTestDispatcher(testScheduler)) { vm.controls.collect { seen.add(it) } }

        vm.requestHandled(taken(request))

        assertNull(vm.controls.value.request)
        assertFalse(vm.controls.value.playing)
        assertFalse(vm.controls.value.following)
        assertTrue(seen.none { it.request == null && (it.following || it.playing) })
        collector.cancel()
    }

    @Test
    fun aRequestWithoutTargetIsClearedAndLeavesFollowAndPlayback() = runTest {
        val vm = viewModel()
        vm.togglePlay(0, 1_000)
        vm.follow()
        val request = MapRequest.ShowSelection(null, null)
        selections.requestMap(request)

        vm.requestHandled(CameraStep(emptyList(), handled = request))

        assertNull(vm.controls.value.request)
        assertTrue(vm.controls.value.playing)
        assertTrue(vm.controls.value.following)
    }

    @Test
    fun anOldRequestDoesNotClearANewerOne() {
        val vm = viewModel()
        val old = MapRequest.ShowPlayhead(5)
        val newer = MapRequest.ShowPlayhead(5)
        selections.requestMap(old)
        selections.requestMap(newer)

        vm.requestHandled(taken(old))

        assertSame(newer, selections.mapRequest.value)
    }

    @Test
    fun navigatingAsksForTheNewPlayhead() = runTest {
        repeat(3) { locs.save(aLoc(time = t0.plusSeconds(60L * it))) }
        repeat(3) { locs.save(aLoc(latitude = 52.5, time = t0.plusSeconds(600 + 60L * it))) }
        settings.set("detection.minStopLocs", 3)
        val vm = viewModel()

        vm.uiState.test {
            while (awaitItem().features == null) Unit
            vm.movePlayhead(t0Millis)
            vm.follow()

            assertTrue(vm.navigate(forward = true))

            assertFalse(vm.controls.value.following) // already before the camera has answered

            val request = vm.controls.value.request as MapRequest.ShowPlayhead
            assertEquals(t0Millis + 600_000, request.timeMillis)
            assertEquals(t0Millis + 600_000, vm.controls.value.playheadMillis)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun myLocationAsksForThatPlace() {
        val vm = viewModel()

        vm.showMyLocation(GeoPoint(51.0, 4.0))

        val request = vm.controls.value.request as MapRequest.MyLocation
        assertEquals(GeoPoint(51.0, 4.0), GeoPoint(request.latitude, request.longitude))
    }

    @Test
    fun zoomToSelectionAsksForTheSelectionAndThePlayhead() {
        val vm = viewModel()
        val selection = Selection(1, 2, SelectionKind.RANGE)

        vm.zoomToSelection()
        assertNull(vm.controls.value.request)

        vm.select(selection)
        vm.movePlayhead(7)
        vm.zoomToSelection()

        val request = vm.controls.value.request as MapRequest.ShowSelection
        assertEquals(selection, request.selection)
        assertEquals(7L, request.playheadMillis)
    }

    @Test
    fun theCameraGetsTheCursorAndFollowsOnlyWhileTrackingAndFollowing() = runTest {
        locs.save(aLoc(latitude = 52.0, time = t0))
        locs.save(aLoc(latitude = 52.2, time = t0.plusSeconds(100)))
        val vm = viewModel()

        vm.uiState.test {
            var state = awaitItem()
            while (state.features == null) state = awaitItem()
            val idle = vm.cameraInput(state, vm.controls.value)
            assertEquals(MapWindowKey(TimeFilter.Last24Hours, null), idle.window)
            assertTrue(idle.windowIsCurrent)
            assertNull(idle.follow)
            assertNull(idle.cursor)

            tracking.value = true
            state = awaitItem()
            vm.movePlayhead(t0Millis)

            val input = vm.cameraInput(state, vm.controls.value)
            assertEquals(GeoPoint(52.2, 5.0), input.follow)
            assertEquals(GeoPoint(52.0, 5.0), input.cursor)
            assertNull(vm.cameraInput(state, vm.controls.value.copy(following = false)).follow)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun theWindowKeyChangesWithTheViewedLog() = runTest {
        locs.save(aLoc(time = t0))
        val own = testViewedData(locs, estimates, settings)
        val current = MutableStateFlow(Current(null, settings.settings.value))
        val data = object : ViewedData by own {
            override val current = current
        }
        val vm = MapViewModel(
            testTrackAnalysis(data, clock), settings, selections, FakeMarkerActions(), flowOf(false), tracking, clock, Dispatchers.Unconfined,
        )

        vm.uiState.test {
            var state = awaitItem()
            while (state.window == null) state = awaitItem()
            assertEquals(MapWindowKey(TimeFilter.Last24Hours, null), state.window)

            current.value = Current("export", settings.settings.value)

            assertFalse(vm.showsCurrentRange(state))
            assertFalse(vm.cameraInput(state, vm.controls.value).windowIsCurrent)
            do state = awaitItem() while (state.window?.log != "export")
            assertTrue(vm.showsCurrentRange(state))
            cancelAndIgnoreRemainingEvents()
        }
    }
}
