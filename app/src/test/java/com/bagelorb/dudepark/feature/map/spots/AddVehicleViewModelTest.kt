package com.bagelorb.dudepark.feature.map.spots

import com.bagelorb.dudepark.core.location.LocResult
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.feature.map.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class AddVehicleViewModelTest {
    private val day = SpotDay()
    private val location = FakeLocationSource()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() =
        AddVehicleViewModel(day.finder, day.actions, day.vehicleActions, location, day.locs.observeLatest(), day.settings, day.clock)

    private val AddVehicleViewModel.state get() = uiState.value
    private val here = Place(52.2, 5.2)

    @Test
    fun itIsAddedWhereTheUserPoints() = runTest {
        val vm = viewModel()
        vm.chooseTransport(Transport.BICYCLE)
        vm.rename(" Gazelle ")

        vm.addAt(here)

        val pin = day.pins.stored.single()
        assertEquals(here, Place(pin.latitude, pin.longitude))
        assertEquals(Triple("Gazelle", Transport.BICYCLE, true), pin.vehicle?.let { Triple(it.name, it.transport, it.isTracked) })
        assertTrue(vm.state.isDone)
    }

    @Test
    fun itCanHaveNoPlaceYet() = runTest {
        val vm = viewModel()

        vm.addWithoutPlace()

        assertEquals(listOf(Transport.VEHICLE to null), day.vehicles.stored.map { it.transport to it.name })
        assertEquals(0, day.pins.stored.size)
        assertTrue(vm.state.isDone)
    }

    @Test
    fun aChosenGuessBecomesTheVehicleWithItsEarlierParkings() = runTest {
        day.vehicles.add(Vehicle(0, Transport.BICYCLE, 0, isTracked = false))
        val guess = day.vehicles.stored.single()
        day.addPin(1, east = 0.0, minutesAgo = 600, transport = Transport.BICYCLE, vehicle = guess)
        day.addPin(2, transport = Transport.BICYCLE, vehicle = guess)
        val vm = viewModel()

        vm.choose(vm.state.places?.first { it.source == SpotSource.Pin(2) })
        assertEquals(Transport.BICYCLE, vm.state.transport)
        vm.rename("Gazelle")
        vm.addAt(here)

        assertEquals(listOf("Gazelle", "Gazelle"), day.pins.stored.map { it.vehicle?.name })
        assertTrue(day.pins.stored.all { it.vehicle?.isTracked == true })
        assertTrue(vm.state.isDone)
    }

    @Test
    fun aGuessOfACarThatIsABicycleAfterAllIsANewVehicle() = runTest {
        day.addPin(1)
        val vm = viewModel()
        vm.choose(vm.state.places?.single())
        vm.chooseTransport(Transport.BICYCLE)

        vm.addAt(here)

        assertEquals(listOf(Transport.BICYCLE), day.vehicles.stored.filter { it.isTracked }.map { it.transport })
    }

    @Test
    fun whereMyOtherCarStandsIsNoPlaceToChoose() = runTest {
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Van"))
        day.addPin(1, vehicle = day.vehicles.stored.single())

        assertEquals(emptyList<Any>(), viewModel().state.places)
    }

    @Test
    fun theMapStartsWhereThePhoneIsAndThePermissionIsAskedOnce() = runTest {
        location.lastKnown = aLoc(latitude = 51.0)
        location.autoResponse = LocResult.PermissionMissing(approximateOnly = false)
        val vm = viewModel()
        assertEquals(51.0, vm.state.latestLoc?.latitude)
        assertTrue(vm.state.permissionPromptPending)

        vm.onPermissionPromptShown()
        vm.onPermissionResult()
        assertFalse("refused", vm.state.permissionPromptPending)

        location.autoResponse = LocResult.Received(aLoc(latitude = 51.5))
        vm.onPermissionResult()
        assertEquals(51.5, vm.state.latestLoc?.latitude)
    }

    @Test
    fun theMapIsAsWideAsTheSettingSays() {
        val box = around(GeoPoint(52.0, 5.0), 1000.0)

        assertEquals(1000.0, metersBetween(Place(52.0, box.west), Place(52.0, box.east)), 5.0)
        assertEquals(1000.0, metersBetween(Place(box.south, 5.0), Place(box.north, 5.0)), 5.0)
    }

    @Test
    fun tappingTwiceAddsOne() = runTest {
        val vm = viewModel()

        vm.addWithoutPlace()
        vm.addWithoutPlace()
        vm.addAt(here)

        assertEquals(1, day.vehicles.stored.size)
    }

    @Test
    fun theMapIsMovedOnceTheUserPutItSomewhereElse() {
        val start = GeoPoint(52.0, 5.0)

        assertFalse("before it is loaded", isMoved(start, null, 1000))
        assertFalse("nearly there", isMoved(start, GeoPoint(52.00001, 5.0), 1000))
        assertTrue(isMoved(start, GeoPoint(52.001, 5.0), 1000))
        assertFalse("it went nowhere yet", isMoved(null, GeoPoint(52.001, 5.0), 1000))
    }
}
