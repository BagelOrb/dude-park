package com.bagelorb.dudepark.feature.map.parkings

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.parkings.TripHistory
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.history.OfVehicle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/** The history of a day with two drives, the last of which left the pin of the red car. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class HistoryViewModelTest {
    private val day = ParkingDay()
    private lateinit var red: Vehicle
    private lateinit var blue: Vehicle
    private val outcomes = mutableListOf<ParkingEdit>()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun TestScope.viewModel(vehicleId: Long? = null): HistoryViewModel {
        day.record()
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Red car"))
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Blue car"))
        red = day.vehicles.stored[0]
        blue = day.vehicles.stored[1]
        day.addPin(1, vehicle = red)
        val own = OwnData(day.locs, day.estimates, day.marks, day.settings, FakeClassCorrectionRepository())
        val history = TripHistory(own, day.pins, day.clock, Dispatchers.Unconfined)
        return HistoryViewModel(history, day.vehicleActions, day.settings, vehicleId).also { vm ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.outcomes.collect { outcomes += it } }
        }
    }

    private fun HistoryViewModel.names() = uiState.value.entries.map { it.vehicle?.name }

    @Test
    fun itStartsWithTheVehicleItWasOpenedFromAndCanShowAll() = runTest {
        val vm = viewModel(vehicleId = 1)

        assertEquals("Red car", vm.uiState.value.vehicle?.name)
        assertEquals(listOf("Red car"), vm.names())
        assertFalse(vm.uiState.value.isLoading)

        vm.show(OfVehicle.Any)
        assertEquals(listOf("Red car", null), vm.names())

        vm.show(OfVehicle.None)
        assertEquals(listOf<String?>(null), vm.names())
    }

    @Test
    fun aMissedTripIsGivenToAVehicleAndUndoTakesThatBack() = runTest {
        val vm = viewModel()
        val before = day.pins.stored
        vm.select(vm.uiState.value.entries.last().item.key)

        vm.assign(blue)
        assertEquals(listOf("Red car", "Blue car"), vm.names())
        assertEquals(ParkingEdit.Kind.ASSIGNED, outcomes.single().kind)

        vm.undo(outcomes.single())
        assertEquals(listOf("Red car", null), vm.names())
        assertEquals(before, day.pins.stored)
    }

    @Test
    fun theTripThatIsGivenAwayStaysInViewUntilItIsUnselected() = runTest {
        val vm = viewModel(vehicleId = 1)
        vm.select(vm.uiState.value.entries.single().item.key)

        vm.assign(blue)
        assertEquals(listOf("Blue car"), vm.names())

        vm.select(null)
        assertEquals(emptyList<String>(), vm.names())
    }

    @Test
    fun walkingIsThereWhenAskedForAndCanNotBeGivenToAVehicle() = runTest {
        val vm = viewModel()
        vm.toggle(ActivityClass.ON_FOOT)

        assertEquals(ActivityClass.ON_FOOT, vm.uiState.value.entries.first().item.activityClass)
        vm.select(vm.uiState.value.entries.first().item.key)
        vm.assign(blue)
        assertEquals(emptyList<ParkingEdit>(), outcomes)

        vm.toggle(ActivityClass.ON_FOOT)
        assertEquals(2, vm.uiState.value.entries.size)
    }

    @Test
    fun theMapHasSoManyFromTheFirstInViewOn() = runTest {
        day.settings.set(SettingKeys.PINS_HISTORY_TRIPS, 1)
        val vm = viewModel()
        val state = vm.uiState.value
        val (newest, older) = state.entries

        assertEquals(1, state.onMap)
        assertEquals(listOf(newest), onMapFrom(state.entries, 0, 1))
        assertEquals(listOf(older), onMapFrom(state.entries, 1, 1))
        assertEquals("the last ones are there to the end", listOf(newest, older), onMapFrom(state.entries, 1, 10))
    }

    @Test
    fun comingBackLaterStillHasWhatWasFound() = runTest {
        day.record()
        val own = OwnData(day.locs, day.estimates, day.marks, day.settings, FakeClassCorrectionRepository())
        val vm = HistoryViewModel(TripHistory(own, day.pins, day.clock, Dispatchers.Unconfined), day.vehicleActions, day.settings, null)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }.run {
            cancel()
            advanceTimeBy(10_000)
        }

        val sizes = mutableListOf<Int>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { sizes += it.entries.size } }
        assertEquals(setOf(2), sizes.toSet())
    }
}
