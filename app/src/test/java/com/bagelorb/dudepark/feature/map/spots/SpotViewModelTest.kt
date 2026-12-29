package com.bagelorb.dudepark.feature.map.spots

import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.spots.SpotActions
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.ViewModel::class)
class SpotViewModelTest {
    private val day = SpotDay()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.watched(source: SpotSource) = SpotViewModel(source, day.finder, day.actions, day.vehicleActions, day.locs.observeLatest(), day.settings)
        .also { backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { it.uiState.collect {} } }

    @Test
    fun aPinCanBeRemovedAndPutBack() = runTest {
        day.record()
        day.addPin()
        val vm = watched(SpotSource.Pin(1))
        assertTrue(vm.uiState.value.canRemove)

        vm.remove()
        assertNull(vm.uiState.value.spot)

        vm.undoRemoval()
        assertEquals(SpotSource.Pin(1), vm.uiState.value.spot?.source)
        assertNull(vm.uiState.value.removal)
    }

    @Test
    fun aPinIsToldWithTheTripThatEndedThere() = runTest {
        day.record()
        day.addPin()

        val trip = (watched(SpotSource.Pin(1)).uiState.value.trip as TripSearch.Done).trip

        assertEquals(6_000.0, checkNotNull(trip).meters, 700.0)
    }

    @Test
    fun aVehicleThatLeavesGetsItsNewTripWhichGrowsWithEachLoc() = runTest {
        day.record()
        day.vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Volvo"))
        day.addPin(vehicle = day.vehicles.stored.single())
        val vm = watched(SpotSource.Pin(1))
        assertFalse(vm.uiState.value.isUnderWay)

        val leftMillis = day.log.now.toEpochMilli()
        day.driveOn(minutes = 5)
        day.pins.apply(PinChanges(mapOf(1L to leftMillis), emptySet(), emptyList()))

        assertTrue(vm.uiState.value.isUnderWay)
        val way = vm.uiState.value.way
        assertEquals(checkNotNull(vm.uiState.value.spot).place.toGeoPoint(), way.first())

        day.driveOn(minutes = 1)
        assertTrue(vm.uiState.value.way.last().longitude > way.last().longitude)
    }

    @Test
    fun anotherNameForTheVehicleIsShownWithoutReadingTheLogAgain() = runTest {
        day.record()
        day.addPin()
        val vm = watched(SpotSource.Pin(1))
        val trip = vm.uiState.value.trip

        day.vehicleActions.edit(1) { it.copy(name = "Volvo") }

        assertEquals("Volvo", vm.uiState.value.spot?.vehicle?.name)
        assertSame(trip, vm.uiState.value.trip)
    }

    @Test
    fun aPinOfTheWrongVehicleIsSwappedAndBack() = runTest {
        day.addPin()
        day.addPin(id = 2, east = 0.0, minutesAgo = 90)
        day.vehicleActions.edit(1) { it.copy(name = "Volvo") }
        day.vehicleActions.edit(2) { it.copy(name = "Fiat") }
        val vm = watched(SpotSource.Pin(1))
        val fiat = vm.uiState.value.swap.options.first()

        vm.swap(fiat)
        assertEquals("Fiat", vm.uiState.value.spot?.vehicle?.name)

        vm.undoSwap()
        assertEquals("Volvo", vm.uiState.value.spot?.vehicle?.name)
        assertEquals(SwapState(listOf(fiat, SwapOption.New)), vm.uiState.value.swap)
    }

    @Test
    fun undoingASwapThatATripWentOnFromIsTooLate() = runTest {
        day.addPin()
        val vm = watched(SpotSource.Pin(1))
        vm.swap(SwapOption.New)
        day.pins.apply(PinChanges(mapOf(1L to day.clock.millis()), emptySet(), emptyList()))

        vm.undoSwap()

        assertEquals(SwapState(isTooLateToUndo = true), vm.uiState.value.swap)
    }

    @Test
    fun aPossibleSpotCannotBeRemoved() = runTest {
        val vm = watched(SpotSource.RideEnd(Transport.VEHICLE, 1000, Place(52.0, 5.0)))
        assertFalse(vm.uiState.value.canRemove)
    }

    @Test
    fun aRemovedMarkIsShownAgainAfterUndo() = runTest {
        val mark = checkNotNull(day.marks.add(1_000, LatLon(52.1, 5.1), "level 2"))
        val vm = watched(SpotSource.Mark(mark.id))
        vm.remove()
        assertNull(vm.uiState.value.spot)

        vm.undoRemoval()

        assertEquals(SpotSource.Mark(mark.id), vm.uiState.value.spot?.source)
    }

    @Test
    fun aSecondTapOnRemoveKeepsTheUndo() = runTest {
        day.addPin()
        var refuse = false
        val once = object : SpotActions by day.actions {
            override suspend fun remove(spot: ParkingSpot) = if (refuse) null else day.actions.remove(spot).also { refuse = true }
        }
        // The state isn't followed, so it still shows the spot at the second tap, as when that comes before the first is done.
        val vm = SpotViewModel(SpotSource.Pin(1), day.finder, once, day.vehicleActions, day.locs.observeLatest(), day.settings)
        val following = launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.first { it.spot != null } }
        following.join()

        vm.remove()
        vm.remove()

        assertNotNull(vm.uiState.first { it.removal != null }.removal)
    }

    @Test
    fun comingBackKeepsTheTripInViewWhileTheLogIsReadAgain() = runTest {
        day.record()
        day.addPin()
        val vm = SpotViewModel(SpotSource.Pin(1), day.finder, day.actions, day.vehicleActions, day.locs.observeLatest(), day.settings)
        val trips = mutableListOf<TripSearch>()
        suspend fun visit() {
            val seeing = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { trips += it.trip } }
            seeing.cancelAndJoin()
        }
        visit()
        assertTrue(trips.last() is TripSearch.Done)
        trips.clear()
        delay(6_000)
        runCurrent()

        visit()

        assertTrue("$trips", trips.isNotEmpty() && trips.all { it is TripSearch.Done })
    }

    @Test
    fun theOtherVehiclesAreOnTheMapBesideTheSpot() = runTest {
        val mine = Vehicle(1, Transport.VEHICLE, createdMillis = 0, name = "Volvo")
        val other = Vehicle(2, Transport.VEHICLE, createdMillis = 0, name = "Fiat")
        listOf(mine, other).forEach { day.vehicles.add(it) }
        day.addPin(id = 1, east = 0.0, minutesAgo = 90, vehicle = mine)
        day.addPin(id = 2, east = 6_000.0, minutesAgo = 60, vehicle = other)
        day.addPin(id = 3, vehicle = mine)

        val markers = markersOf(watched(SpotSource.Pin(1)).uiState.value, isMoving = true)

        // Where the vehicle of the spot itself stands now is no other vehicle.
        val easts = listOf(6_000.0, 0.0).map { SimulatedLog.longitudeOf(it) }
        assertEquals(easts, markers.map { it.position.longitude })
        assertEquals("the ring is there instead of its own circle", listOf(10f, null), markers.map { it.accuracyMeters })
    }

    @Test
    fun aMarkIsOnItsMapOnce() = runTest {
        val mark = checkNotNull(day.marks.add(1_000, LatLon(52.1, 5.1), null))

        assertEquals(1, markersOf(watched(SpotSource.Mark(mark.id)).uiState.value, isMoving = false).size)
    }
}
