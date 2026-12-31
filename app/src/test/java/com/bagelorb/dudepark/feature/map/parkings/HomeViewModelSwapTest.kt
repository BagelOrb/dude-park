package com.bagelorb.dudepark.feature.map.parkings

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.SwapOption
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/** Saying on Home that a parking is of another vehicle. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class HomeViewModelSwapTest {
    private val day = ParkingDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(vm: HomeViewModel = day.homeViewModel()) =
        vm.also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    private val HomeViewModel.state get() = uiState.value

    private suspend fun optionsOf(pin: Long) = day.vehicleActions.swapOptions(pin).first()

    @Test
    fun choosingAnotherVehicleInsteadSwapsThemAndStaysWithTheOneThatWasToGoElsewhere() = runTest {
        day.twoTracked()
        val vm = watched()
        val (one, other) = vm.state.answers
        val before = vm.state.answers.map { it.key to it.place }.toSet()
        vm.choose(one)
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.outcomes.test {
            vm.chooseInstead(other, optionsOf((one.source as ParkingSource.Pin).id))

            assertEquals(one.key to HomeMode.DETAILS, vm.state.shown?.key to vm.state.mode)
            assertEquals(setOf(one.key to other.place, other.key to one.place), vm.state.answers.map { it.key to it.place }.toSet())
            val edit = awaitItem()
            assertEquals(ParkingEdit.Kind.SWAPPED, edit.kind)
            vm.undo(edit)
        }
        assertEquals(before, vm.state.answers.map { it.key to it.place }.toSet())
        assertEquals(one.key to HomeMode.DETAILS, vm.state.shown?.key to vm.state.mode)
    }

    @Test
    fun afterASwapWhileChangingTheLocationTheSameVehicleIsRestoredAlsoWhenUndone() = runTest {
        day.twoTracked()
        val saved = SavedStateHandle()
        val vm = watched(day.homeViewModel(saved))
        val (one, other) = vm.state.answers
        vm.choose(one)
        vm.setMode(HomeMode.CHANGE_LOCATION)
        var swaps = 0

        vm.outcomes.test {
            vm.chooseInstead(other, optionsOf((one.source as ParkingSource.Pin).id), onSwap = { swaps++ })
            assertEquals(one.key, watched(day.homeViewModel(saved)).state.shown?.key)

            vm.undo(awaitItem())
        }
        assertEquals(one.key to HomeMode.DETAILS, watched(day.homeViewModel(saved)).state.let { it.shown?.key to it.mode })
        assertEquals(1, swaps)
    }

    @Test
    fun swappingTheAnswerWithTheOneUnderWayStaysWithTheVehicleShown() = runTest {
        day.twoTracked()
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 2, "Jeep"))
        day.addPin(3, east = 3_000.0, minutesAgo = 70, vehicle = day.vehicles.stored.last())
        day.pins.apply(PinChanges(mapOf(3L to day.clock.millis()), emptySet(), emptyList()))
        day.clock.advance(Duration.ofMinutes(1))
        val vm = watched()
        val shown = checkNotNull(vm.state.shown) // nothing was chosen
        val underWay = optionsOf((shown.source as ParkingSource.Pin).id).first { it is SwapOption.Other && it.isUnderWay }

        vm.swap(underWay)

        assertEquals(shown.key to HomeMode.ANSWER, vm.state.shown?.key to vm.state.mode)
    }

    @Test
    fun choosingTheSameVehicleLeavesAsIfItsLocationWasNeverToChange() = runTest {
        day.twoTracked()
        val vm = watched()
        vm.choose(vm.state.answers[1])
        val before = vm.state
        vm.setMode(HomeMode.CHANGE_LOCATION)
        vm.pick(ride())

        vm.chooseInstead(checkNotNull(vm.state.shown), optionsOf(2))

        assertEquals(before, vm.state.copy(picked = null, back = before.back))
    }

    @Test
    fun aBicycleIsNoCarToSwapWith() = runTest {
        day.addPin(1)
        day.addPin(2, transport = Transport.BICYCLE)
        val vm = watched()
        vm.choose(vm.state.answers.first { it.transport == Transport.VEHICLE })
        vm.setMode(HomeMode.CHANGE_LOCATION)

        vm.chooseInstead(vm.state.answers.first { it.transport == Transport.BICYCLE }, optionsOf(1))

        assertEquals(HomeMode.CHANGE_LOCATION, vm.state.mode)
    }
}
