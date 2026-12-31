package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.detection.distanceMeters
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.StandsAt
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.pins.Trip
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** Two cars that stand close together at home, each with its own pin, and what the user says about them. */
@Category(TestKind.Logic::class)
class TwoCarsTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val log = SimulatedLog()
    private val clock = TestClock(log.now)
    private val vehicles = FakeVehicleRepository()
    private val twoCars = FakeParkPinRepository(vehicles, clock)

    private val corrections = FakeClassCorrectionRepository()

    private fun keeper() = testParkPinKeeper(locs, estimates, twoCars, clock = clock, corrections = corrections)

    private var keeper = keeper()

    /** Records what [block] adds to the log, with a look after each loc. */
    private suspend fun record(block: SimulatedLog.() -> Unit) {
        val locsBefore = log.locs.size
        val estimatesBefore = log.estimates.size
        log.block()
        val news = log.estimates.drop(estimatesBefore).associateBy { it.time }
        log.locs.drop(locsBefore).forEach { loc ->
            clock.advance(Duration.between(clock.instant(), loc.time))
            news[loc.time]?.let { estimates.save(it) }
            locs.save(loc)
            keeper.lookSoon()
        }
        clock.advance(Duration.between(clock.instant(), log.now))
    }

    private fun ParkPin.metersFrom(east: Double, north: Double = 0.0) =
        distanceMeters(latitude, longitude, SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(east))

    private fun carsAt() = twoCars.parked.associate { it.vehicle?.name to Math.round(it.metersFrom(0.0) / 1000) }

    /** Every pin that is there, also two of one car. */
    private fun allAt() = twoCars.parked.map { pin -> pin.vehicle?.name to Math.round(pin.metersFrom(0.0) / 1000) }.toSet()
        .also { assertEquals(it.size, twoCars.parked.size) }

    /** The Volvo and the Fiat 30 m from each other at 6 km, where the user has just come home with the Volvo. */
    private suspend fun comeHomeToTheFiat() {
        for ((id, name) in listOf(1L to "Volvo", 2L to "Fiat")) {
            vehicles.add(Vehicle(0, Transport.VEHICLE, id, name))
            val east = if (name == "Volvo") 0.0 else 6000.0
            twoCars.addPin(ParkPin(id, 0, SimulatedLog.latitudeOf(30.0), SimulatedLog.longitudeOf(east), Transport.VEHICLE, 0, vehicle = vehicles.stored.last()))
        }
        record { stay(20).drive(10).stay(60) }
        assertEquals(mapOf("Fiat" to 6L, "Volvo" to 6L), carsAt() - null)
    }

    private val swaps = VehicleActions(vehicles, twoCars, { testParkPinRules }, clock) {}

    private suspend fun swap(from: String, to: String) {
        val pin = twoCars.parked.first { it.vehicle?.name == from }
        val option = swaps.swapOptions(pin.id).first().first { it is SwapOption.Other && it.pin.vehicle?.name == to }
        checkNotNull(swaps.swap(pin.id, option))
    }

    @Test
    fun aSwapAfterTheTripLastsThroughLaterLooksTripsAndARestart() = runTest {
        comeHomeToTheFiat()
        record { drive(10).stay(10) }
        assertEquals("the closest was the Volvo", mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())

        swap("Volvo", "Fiat")
        keeper.lookSoon()
        assertEquals(mapOf("Volvo" to 6L, "Fiat" to 12L), carsAt())

        keeper = keeper()
        record { stay(60) }
        assertEquals("after a restart", mapOf("Volvo" to 6L, "Fiat" to 12L), carsAt())

        record { drive(10).stay(60) }
        assertEquals("the next trip is the Fiat's too", mapOf("Volvo" to 6L, "Fiat" to 18L), carsAt())
    }

    @Test
    fun movingAPinToWhereATripBeganDoesNotLetThatTripTakeIt() = runTest {
        comeHomeToTheFiat()
        val start = log.locs.last()
        twoCars.move(twoCars.parked.first { it.vehicle?.name == "Volvo" }.id, LatLon(start.latitude + 0.00018, start.longitude)) // 20 m
        record { drive(10).stay(10) }
        assertEquals(mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())

        twoCars.move(2, LatLon(start.latitude, start.longitude))
        keeper.lookSoon()
        assertEquals(mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())

        keeper = keeper()
        record { stay(60) }
        assertEquals("after a restart", mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())
    }

    @Test
    fun drivingOffRightAfterMovingAPinStillTakesIt() = runTest {
        comeHomeToTheFiat()
        val volvo = twoCars.parked.first { it.vehicle?.name == "Volvo" }
        clock.advance(Duration.ofSeconds(30))
        twoCars.move(volvo.id, LatLon(volvo.latitude + 0.00009, volvo.longitude)) // 10 m
        clock.advance(Duration.ofSeconds(-30))

        record { drive(10).stay(60) }

        assertEquals(mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())
    }

    @Test
    fun aSwapOnTheWayGivesTheNewPinTheRightVehicle() = runTest {
        comeHomeToTheFiat()
        record { drive(6) }
        assertEquals(mapOf("Fiat" to 6L), carsAt())

        swap("Fiat", "Volvo")
        assertEquals(mapOf("Volvo" to 6L), carsAt())

        record { drive(4).stay(60) }
        assertEquals(mapOf("Volvo" to 6L, "Fiat" to 12L), carsAt())
    }

    @Test
    fun aSwapLastsWhenTheTripGoesOnAfterTrackingWasStopped() = runTest {
        comeHomeToTheFiat()
        record { drive(5) }
        keeper.onTrackingStopped()
        swap("Volvo", "Fiat")

        record { drive(5).stay(60) }

        assertEquals(setOf("Volvo" to 6L, "Fiat" to 12L), allAt())
    }

    @Test
    fun aCarThatTheUserSaidIsAnOlderParkingIsOnlyThereWhenTheTripGoesOn() = runTest {
        val older = ParkPin(3, 1, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(3000.0), Transport.VEHICLE, 0)
        twoCars.addPin(older)
        comeHomeToTheFiat()
        record { drive(5) }
        keeper.onTrackingStopped()
        val volvo = vehicles.stored.first { it.name == "Volvo" }
        checkNotNull(swaps.place(volvo, StandsAt(older.timeMillis, Place(older.latitude, older.longitude), twoCars.stored.first { it.id == older.id }, isFound = true)))

        record { drive(5).stay(60) }

        assertEquals(listOf("Volvo" to 3L), allAt().filter { it.first == "Volvo" })
    }

    @Test
    fun aMergedDriveOfOneCarLeavesTheTripsOfTheOther() = runTest {
        for ((id, name) in listOf(1L to "Volvo", 2L to "Fiat")) {
            vehicles.add(Vehicle(0, Transport.VEHICLE, id, name))
            val east = if (name == "Volvo") 0.0 else 6000.0
            twoCars.addPin(ParkPin(id, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east), Transport.VEHICLE, 0, vehicle = vehicles.stored.last()))
        }
        record { stay(20).drive(10).stay(60) }
        record { drive(10, -600.0).stay(60).drive(10).stay(60) }
        val start = log.locs.first().time.toEpochMilli()

        corrections.add(start + 19 * 60_000L, start + 31 * 60_000L, ActivityClass.BICYCLE)
        keeper.onClassesChanged(start + 19 * 60_000L)

        assertEquals(1, twoCars.parked.count { it.vehicle?.name == "Volvo" })
        assertEquals(1, twoCars.parked.count { it.vehicle?.name == "Fiat" })
    }

    @Test
    fun undoingAMergeOfASwappedTripLeavesEachCarInOnePlace() = runTest {
        comeHomeToTheFiat()
        record { drive(10).stay(60) }
        swap("Volvo", "Fiat")
        val swapped = setOf("Volvo" to 6L, "Fiat" to 12L)
        assertEquals(swapped, allAt())
        val start = log.locs.first().time.toEpochMilli()

        val merge = corrections.add(start + 89 * 60_000L, start + 101 * 60_000L, ActivityClass.BICYCLE)
        keeper.onClassesChanged(merge.startMillis)
        corrections.delete(merge.id)
        keeper.onClassesChanged(merge.startMillis)

        assertEquals(swapped, allAt())
    }

    @Test
    fun aCarThatAMergePutsBackIsNotTakenByTheTripOfTheOther() = runTest {
        comeHomeToTheFiat()
        record { drive(10).stay(60) }
        val wayOut = twoCars.parked.first { it.vehicle?.name == "Volvo" }
        record { drive(10, -600.0).stay(60) }
        val from = Place(SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0))
        val out = Place(wayOut.latitude, wayOut.longitude)
        val trip = Trip(Transport.VEHICLE, listOf(from), wayOut.timeMillis - 600_000, out, wayOut.timeMillis, ended = true)
        checkNotNull(swaps.assign(trip, null))
        val volvo = twoCars.parked.first { it.vehicle?.name == "Volvo" }
        twoCars.move(volvo.id, LatLon(volvo.latitude - 0.0009, volvo.longitude)) // 100 m, so that the Fiat is the closest
        record { drive(10).stay(60) }
        assertEquals(mapOf("Volvo" to 6L, "Fiat" to 12L), carsAt() - null)
        val start = log.locs.first().time.toEpochMilli()

        corrections.add(start + 159 * 60_000L, start + 171 * 60_000L, ActivityClass.BICYCLE)
        keeper.onClassesChanged(start + 159 * 60_000L)

        assertEquals(mapOf("Volvo" to 6L, "Fiat" to 12L), carsAt() - null)
    }

    @Test
    fun swappingBackLastsToo() = runTest {
        comeHomeToTheFiat()
        record { drive(10).stay(10) }
        swap("Volvo", "Fiat")
        keeper.lookSoon()
        swap("Fiat", "Volvo")

        record { stay(60) }

        assertEquals(mapOf("Fiat" to 6L, "Volvo" to 12L), carsAt())
    }
}
