package com.bagelorb.dudepark.feature.map.spots

import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.spots.SpotUndo
import com.bagelorb.dudepark.core.spots.StoredSpotActions
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.CameraTarget
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val day = SpotDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(vm: HomeViewModel = day.homeViewModel()) =
        vm.also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    private val HomeViewModel.state get() = uiState.value

    @Test
    fun theNewestSpotIsShownAndAnotherCanBeChosen() = runTest {
        day.addPin()
        day.addPin(2, east = 6_000.0, transport = Transport.BICYCLE, minutesAgo = 50)
        val vm = watched()
        assertEquals(SpotSource.Pin(1), vm.state.shown?.source)

        vm.choose(vm.state.answers[1])

        assertEquals(SpotSource.Pin(2), vm.state.shown?.source)
    }

    @Test
    fun theOtherSpotsAreLookedForOnlyWhileTheyAreListed() = runTest {
        day.record()
        day.addPin()
        val vm = watched()
        assertNull(vm.state.others)

        vm.setMode(HomeMode.OTHERS)
        assertEquals(1, vm.state.others?.size)
        assertTrue(cameraOf(vm.state, null) is CameraTarget.Fit)
        assertEquals(listOf(SpotMarker.Numbered::class, SpotMarker.Pin::class), markersOf(vm.state).map { it::class })

        vm.setMode(HomeMode.ANSWER)
        assertNull(vm.state.others)
    }

    @Test
    fun itWasHereReplacesTheShownSpotAndUndoBringsItBack() = runTest {
        day.record()
        day.addPin()
        val vm = watched()
        vm.setMode(HomeMode.OTHERS)
        val right = vm.state.others!!.single()

        vm.outcomes.test {
            vm.correctTo(right)

            assertEquals(right.place, vm.state.shown?.place)
            assertEquals(1, vm.state.answers.size)
            assertEquals(HomeMode.ANSWER, vm.state.mode)
            vm.undo(awaitItem().undo!!)
        }
        assertEquals(SpotSource.Pin(1), vm.state.shown?.source)
    }

    @Test
    fun aPlaceIsPointedOutAsParkedNow() = runTest {
        val vm = watched()
        vm.setMode(HomeMode.PLACING)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals(day.clock.millis(), vm.state.shown?.timeMillis)
        assertEquals(Place(52.5, 5.5), vm.state.shown?.place)
        assertEquals(HomeMode.ANSWER, vm.state.mode)
    }

    @Test
    fun aSpotThatWasLeftIsNotRemovedByPointingOutANewOne() = runTest {
        day.addPin()
        day.pins.apply(com.bagelorb.dudepark.domain.pins.PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))
        val vm = watched()
        assertEquals(day.clock.millis(), vm.state.shown?.leftMillis)

        vm.placeAt(Place(52.5, 5.5))

        assertEquals(PinRemoval.By.TRIP, day.pins.stored.single().removal?.by)
    }

    @Test
    fun aRefusedCorrectionSaysSo() = runTest {
        val vm = watched(HomeViewModel(day.finder, StoredSpotActions(NoParkingMarks, day.pins, day.photos) {}, day.locs.observeLatest(), day.settings, day.clock))

        vm.outcomes.test {
            vm.placeAt(Place(52.5, 5.5))
            assertEquals(SpotEdit(null as SpotUndo?), awaitItem())
        }
    }

    @Test
    fun nothingIsClaimedBeforeTheStoredSpotsAreRead() {
        assertNull(cameraOf(day.homeViewModel().uiState.value, null))
    }

    @Test
    fun undoingTheRemovalOfAnOldMarkLeavesTheAnswerAlone() = runTest {
        val old = checkNotNull(day.marks.add(1_000, 52.1, 5.1, null))
        day.clock.advance(Duration.ofMinutes(1))
        val vm = watched()
        vm.placeAt(Place(52.5, 5.5))
        val answer = vm.state.answers

        day.clock.advance(Duration.ofMinutes(1))
        val undo = checkNotNull(day.actions.remove(ParkingSpot(SpotSource.Mark(old.id), 1_000, Place(52.1, 5.1), null)))
        day.actions.undo(undo)

        assertEquals(answer, vm.state.answers)
    }
}
