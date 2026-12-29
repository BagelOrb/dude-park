package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import kotlin.random.Random
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/** Random days (the same in every run) against a plain model of where the car and the bicycle were left. */
@Category(TestKind.Simulation::class)
class RandomDaysTest {
    private data class Parked(val transport: Transport, val east: Double, val north: Double) {
        fun isAt(other: Parked) = transport == other.transport && Math.hypot(east - other.east, north - other.north) < NEAR

        /** Whether a ride from here takes a pin at [pin]. */
        fun isWithinReachOf(pin: Parked) = transport == pin.transport && metersTo(pin) < 500

        fun metersTo(other: Parked) = Math.hypot(east - other.east, north - other.north)

        fun isAt(pin: ParkPin) = transport == pin.transport &&
            distanceMeters(pin.latitude, pin.longitude, SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(east)) < NEAR
    }

    private class Day(seed: Int) {
        private val random = Random(seed)
        val log = SimulatedLog()
        val parked = mutableListOf<Parked>()

        /** Where each ride went, whatever it left from. */
        val rides = mutableListOf<Pair<Parked, Parked>>()

        init {
            log.stay(random.nextInt(10, 120))
            repeat(random.nextInt(2, 6)) {
                val transport = if (random.nextInt(3) > 0) Transport.VEHICLE else Transport.BICYCLE
                ride(transport)
                if (random.nextBoolean()) thereAndBack() else log.stay(random.nextInt(8, 200))
            }
            log.stay(60)
        }

        private fun ride(transport: Transport) {
            val from = here(transport)
            val direction = if (random.nextBoolean()) 1 else -1
            val (type, other, speed) = when (transport) {
                Transport.VEHICLE -> Triple(ActivityType.IN_VEHICLE, ActivityType.ON_BICYCLE, 600.0)
                Transport.BICYCLE -> Triple(ActivityType.ON_BICYCLE, ActivityType.IN_VEHICLE, 250.0)
            }
            // One rarely leaves or arrives just when a loc comes in.
            log.go(1, direction * speed * random.nextDouble(), type = type)
            log.go(random.nextInt(3), direction * speed, type = listOf(other, ActivityType.STILL).random(random))
            log.go(random.nextInt(6, 40), direction * speed, type = type)
            log.go(1, direction * speed * random.nextDouble(), type = type)
            parked.removeAll { it.isAt(from) }
            val to = here(transport)
            parked.removeAll { it.isAt(to) }
            parked += to
            rides += from to to
        }

        /** A walk away from what was just parked, a while there, and back to it. */
        private fun thereAndBack() {
            val minutes = random.nextInt(3, 10)
            log.walk(minutes).stay(random.nextInt(8, 200)).walk(minutes, -80.0)
        }

        private fun here(transport: Transport) = Parked(transport, log.east, log.north)
    }

    /** The pins of [day] with a look per loc, the app starting anew every [restartMinutes]. */
    private fun pinsOf(
        day: Day,
        restartMinutes: Int,
        start: Parked? = null,
        vehicle: Vehicle? = null,
    ): List<ParkPin> {
        val settings = testSettingsRepository()
        val locs = FakeLocRepository()
        val estimates = FakeActivityEstimateRepository()
        val pins = FakeParkPinRepository()
        start?.let { pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(it.north), SimulatedLog.longitudeOf(it.east), it.transport, 0, vehicle = vehicle)) }
        val clock = TestClock(SimulatedLog().now)
        var keeper = testParkPinKeeper(locs, estimates, pins, settings, clock)
        runTest {
            day.log.locs.forEachIndexed { i, loc ->
                clock.advance(Duration.between(clock.instant(), loc.time))
                estimates.save(day.log.estimates[i])
                locs.save(loc)
                if (i % restartMinutes == restartMinutes - 1) keeper = testParkPinKeeper(locs, estimates, pins, settings, clock)
                keeper.lookSoon()
            }
        }
        return pins.parked
    }

    private fun assertPins(restartMinutes: Int) {
        val wrong = (1..DAYS).mapNotNull { seed ->
            val day = Day(seed)
            val pins = pinsOf(day, restartMinutes)
            val isRight = pins.size == day.parked.size && day.parked.all { place -> pins.any(place::isAt) }
            if (isRight) null else "$seed: ${day.parked.map { it.transport to it.east }}, but ${pins.map { it.transport to eastOf(it) }}"
        }
        assertEquals("${wrong.size} of $DAYS days", "", wrong.joinToString("\n"))
    }

    private fun eastOf(pin: ParkPin) = Math.round((pin.longitude - SimulatedLog.longitudeOf(0.0)) / (SimulatedLog.longitudeOf(1.0) - SimulatedLog.longitudeOf(0.0)))

    @Test
    fun thePinsAreWhereTheCarAndTheBicycleWereLeft() = assertPins(restartMinutes = Int.MAX_VALUE)

    /** Where the tracked car is after the rides: it goes along with those that leave from it, but for ones that leave from a guess that is clearly closer. */
    private fun trackedCarAfter(rides: List<Pair<Parked, Parked>>, start: Parked): Parked {
        var car = start
        val guesses = mutableListOf<Parked>()
        for ((from, to) in rides.filter { it.first.transport == Transport.VEHICLE }) {
            val guess = guesses.filter { from.isWithinReachOf(it) }.minByOrNull(from::metersTo)
            val isWithCar = from.isWithinReachOf(car) && (guess == null || from.metersTo(guess) + NEAR >= from.metersTo(car))
            if (isWithCar) car = to else guess?.let(guesses::remove)
            guesses.removeAll { it.isAt(to) }
            if (!isWithCar) guesses += to
        }
        return car
    }

    @Test
    fun myCarIsWhereTheLastRideFromItWent() {
        val myCar = Vehicle(9, Transport.VEHICLE, 0, "Red car")
        for (restartMinutes in listOf(Int.MAX_VALUE, 30)) {
            val wrong = (1..DAYS).mapNotNull { seed ->
                val day = Day(seed)
                val start = Parked(Transport.VEHICLE, 0.0, 0.0)
                val car = trackedCarAfter(day.rides, start)
                val pins = pinsOf(day, restartMinutes, start = start, vehicle = myCar).filter { it.vehicle?.id == myCar.id }
                if (car.isAt(pins.singleOrNull() ?: return@mapNotNull "$seed: $pins")) null else "$seed: $car, but ${pins.map(::eastOf)}"
            }
            assertEquals("restarts every $restartMinutes min", "", wrong.joinToString("\n"))
        }
    }

    @Test
    fun soTheyAreWhenTheAppStartsAnewEveryHalfHour() = assertPins(restartMinutes = 30)

    private companion object {
        const val DAYS = 10
        const val NEAR = 100.0
    }
}
