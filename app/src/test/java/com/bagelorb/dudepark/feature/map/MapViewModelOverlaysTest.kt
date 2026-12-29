package com.bagelorb.dudepark.feature.map

import app.cash.turbine.test
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.TimeFilter
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.selection.MapRequest
import com.bagelorb.dudepark.core.selection.SelectionStore
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeMarkerActions
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.core.ui.PinColor
import com.bagelorb.dudepark.core.ui.PinIcon
import com.bagelorb.dudepark.core.ui.PinLook
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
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
import org.junit.experimental.categories.Category

/** The two overlays of the Map: park pins and raw data. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class MapViewModelOverlaysTest {
    private val locs = FakeLocRepository()
    private val settings = testSettingsRepository()
    private val selections = SelectionStore()
    private val actions = FakeMarkerActions()
    private val car = ParkPin(1, 1000, 52.0, 4.0, Transport.VEHICLE, 0)
    private val pins = FakeParkPinRepository().apply { addPin(car) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = testMapViewModel(
        locs, FakeActivityEstimateRepository(), settings, TestClock(), selections = selections, actions = actions, parkPins = pins,
    )

    @Test
    fun bothOverlaysAreOnAtFirstAndAPinOfAnyAgeIsShown() = runTest {
        viewModel().overlays.test {
            val shown = expectMostRecentItem()
            assertTrue(shown.rawData && shown.parkPins)
            assertEquals(listOf(car), shown.pins)
        }
    }

    @Test
    fun eachOverlaySwitchesByItselfAndIsRemembered() = runTest {
        val viewModel = viewModel()
        viewModel.overlays.test {
            expectMostRecentItem()
            viewModel.setShowParkPins(false)
            expectMostRecentItem().let { assertTrue(it.rawData && !it.parkPins && it.pins.isEmpty()) }
            viewModel.setShowRawData(false)
            expectMostRecentItem().let { assertFalse(it.rawData || it.parkPins) }
            viewModel.setShowParkPins(true)
            expectMostRecentItem().let { assertTrue(!it.rawData && it.pins == listOf(car)) }
        }
        assertFalse(settings.settings.value[SettingKeys.MAP_SHOW_RAW_DATA])
        assertTrue(settings.settings.value[SettingKeys.MAP_SHOW_PARK_PINS])
    }

    @Test
    fun thePinsWaitForNoTrack() = runTest {
        val never = object : LocRepository by locs {
            override fun observeBetween(window: TimeWindow) = flow<List<Loc>> { awaitCancellation() }
        }
        val viewModel = testMapViewModel(never, FakeActivityEstimateRepository(), settings, TestClock(), parkPins = pins)

        viewModel.overlays.test { assertEquals(listOf(car), expectMostRecentItem().pins) }
        assertNull(viewModel.uiState.value.features)
    }

    @Test
    fun aChosenLogoAndColourGoToThePinsOfThatTransportOnly() = runTest {
        viewModel().overlays.test {
            assertEquals(
                mapOf(Transport.VEHICLE to PinLook(PinIcon.CAR, PinColor.BLUE), Transport.BICYCLE to PinLook(PinIcon.BICYCLE, PinColor.GREEN)),
                expectMostRecentItem().looks,
            )
            settings.set(SettingKeys.PINS_VEHICLE_ICON, "van")
            settings.set(SettingKeys.PINS_VEHICLE_COLOR, "red")
            assertEquals(
                mapOf(Transport.VEHICLE to PinLook(PinIcon.VAN, PinColor.RED), Transport.BICYCLE to PinLook(PinIcon.BICYCLE, PinColor.GREEN)),
                expectMostRecentItem().looks,
            )
        }
    }

    @Test
    fun withoutTheRawDataNothingIsSelectedOrPlayedAndItComesBackWithIt() = runTest {
        locs.save(aLoc(time = Instant.parse("2026-01-01T10:00:00Z")))
        val viewModel = viewModel()
        val selection = rangeSelection(0, 1000)
        viewModel.select(selection)
        viewModel.movePlayhead(500)
        viewModel.togglePlay(0, 1000)
        val request = MapRequest.ShowPlayhead(500)
        selections.requestMap(request)

        viewModel.setShowRawData(false)

        val off = viewModel.controls.value
        assertNull(off.selection)
        assertNull(off.playheadMillis)
        assertFalse(off.playing)
        assertEquals(request, off.request)
        assertEquals(selection, selections.selection.value) // the Timeline's too

        viewModel.setShowRawData(true)

        assertEquals(selection, viewModel.controls.value.selection)
        assertEquals(500L, viewModel.controls.value.playheadMillis)
    }

    @Test
    fun withoutTheRawDataTheMapFollowsNothing() = runTest {
        val viewModel = viewModel()
        viewModel.follow()
        assertTrue(viewModel.controls.value.following)

        viewModel.setShowRawData(false)

        assertFalse(viewModel.controls.value.following)
    }

    @Test
    fun aTapWithoutTheRawDataKeepsTheHiddenSelection() = runTest {
        val viewModel = viewModel()
        val screen = MapScreenState()
        val gestures = screen.gestures(viewModel, onMove = {}) { null }
        val selection = rangeSelection(0, 1000)
        viewModel.select(selection)
        viewModel.setShowRawData(false)

        gestures.onTap(TapResult(pin = 1), GeoPoint(52.0, 4.0))
        assertEquals(1L, screen.tappedPin)
        gestures.onTap(TapResult(), GeoPoint(52.0, 4.0))
        assertNull(screen.tappedPin)
        assertEquals(selection, selections.selection.value)

        viewModel.setShowRawData(true)
        gestures.onTap(TapResult(), GeoPoint(52.0, 4.0))
        assertNull(selections.selection.value)
    }

    @Test
    fun whatTakesOverTheCameraIsToldButATapOnNothingIsNot() = runTest {
        var moves = 0
        val gestures = MapScreenState().gestures(viewModel(), onMove = { moves++ }) { null }

        gestures.onTap(TapResult(), GeoPoint(52.0, 4.0))
        assertEquals(0, moves)

        gestures.onPan()
        gestures.onDragStart()
        gestures.onTap(TapResult(selection = rangeSelection(0, 1000)), GeoPoint(52.0, 4.0))
        assertEquals(3, moves)
    }

    @Test
    fun anotherTimeRangeTakesOverTheCameraButAnotherFilterDoesNot() = runTest {
        var moves = 0
        val actions = filterActions(viewModel(), onMove = { moves++ })

        actions.onHideInaccurateChange(false)
        assertEquals(0, moves)

        actions.onTimeFilterChange(TimeFilter.All)
        assertEquals(1, moves)
    }

    @Test
    fun deletingAPinGoesThroughTheActions() = runTest {
        viewModel().editing.deleteParkPin(car)

        assertEquals(listOf(FakeMarkerActions.Call.DeleteParkPin(1, 1000)), actions.calls)
    }
}
