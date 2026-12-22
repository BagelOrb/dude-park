package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pins of simulated days, recorded loc by loc as tracking does. */
class ParkPinKeeperTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val pins = FakeParkPinRepository()
    private val settings = testSettingsRepository()
    private val log = SimulatedLog()
    private val clock = TestClock(log.now)
    private var keeper = keeper()

    private fun keeper(from: LocRepository = locs, errors: MutableList<Throwable>? = null) =
        if (errors == null) {
            testParkPinKeeper(from, estimates, pins, settings, clock)
        } else {
            testParkPinKeeper(from, estimates, pins, settings, clock) { _, error -> errors += error }
        }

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
            keeper.onLocSaved()
        }
        clock.advance(Duration.between(clock.instant(), log.now))
    }

    private suspend fun stopTracking() = keeper.onTrackingStopped()

    /** The process died: the keeper remembers nothing. */
    private fun restart() {
        keeper = keeper()
    }

    private fun ParkPin.metersFrom(east: Double, north: Double = 0.0) =
        distanceMeters(latitude, longitude, SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(east))

    private fun assertParked(vararg expected: Pair<Transport, Double>) {
        assertEquals(expected.map { it.first }, pins.parked.map { it.transport })
        expected.zip(pins.parked).forEach { (place, pin) -> assertTrue("$pin", pin.metersFrom(place.second) < 100) }
    }

    @Test
    fun aDriveLeavesOneCarPin() = runTest {
        record { stay(20).drive(10).stay(60) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun drivingOffRemovesThePinWithinMinutes() = runTest {
        record { stay(20).drive(10).stay(60).drive(4) }

        assertParked()
    }

    @Test
    fun aWholeDayLeavesTheCarAtHomeAndTheBicycleAtTheShop() = runTest {
        record { stay(20).drive(10).walk(5).stay(120).walk(5, northPerMinute = -80.0).drive(10, eastPerMinute = -600.0).stay(60).cycle(8).stay(30) }

        assertParked(Transport.VEHICLE to 0.0, Transport.BICYCLE to 2000.0)
    }

    @Test
    fun aPinStaysForDays() = runTest {
        record { stay(20).drive(10).stay(20).walk(10).stay(3 * 24 * 60) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun stoppingTheTrackingAtTheCarSetsThePin() = runTest {
        record { stay(20).drive(10) }
        stopTracking()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun drivingOnAfterStoppingTheTrackingMovesThePin() = runTest {
        record { stay(20).drive(10) }
        stopTracking()
        record { unrecorded(2, eastMeters = 1200.0).drive(10).stay(20) }

        assertParked(Transport.VEHICLE to 13_200.0)
    }

    @Test
    fun aRestartNeitherRepeatsNorForgetsPins() = runTest {
        record { stay(20).drive(10).stay(20) }
        val before = pins.stored
        restart()
        keeper.catchUp()
        record { stay(5) }
        assertEquals(before, pins.stored)

        record { drive(5) }
        assertParked()
    }

    @Test
    fun aTripThatEndedWhileTheAppWasGoneGetsItsPinAtTheStart() = runTest {
        record { stay(20).drive(10) }
        restart()
        clock.advance(Duration.ofHours(3))
        keeper.catchUp()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aPinTheUserDeletedDoesNotComeBack() = runTest {
        record { stay(20).drive(10).stay(20) }
        pins.remove(pins.parked.single().id)
        record { stay(60) }
        restart()
        keeper.catchUp()

        assertParked()
    }

    @Test
    fun waitingNearAnotherPinOnTheWayRemovesNothing() = runTest {
        // A car stands halfway a bus ride that waits there for four minutes; every later look sees less of that ride.
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0))
        record { stay(20).drive(10).stay(3, ActivityType.IN_VEHICLE).drive(10).stay(90) }

        assertParked(Transport.VEHICLE to 6000.0, Transport.VEHICLE to 12_000.0)
    }

    @Test
    fun aTunnelLeavesNoPinAtItsEntrance() = runTest {
        record { stay(20).drive(10).unrecorded(12, eastMeters = 7000.0).drive(10).stay(30) }

        assertParked(Transport.VEHICLE to 19_000.0)
    }

    @Test
    fun nothingHappensWhenSwitchedOff() = runTest {
        settings.set(SettingKeys.PINS_AUTOMATIC, false)
        record { stay(20).drive(10).stay(20) }

        assertEquals(emptyList<ParkPin>(), pins.stored)
    }

    @Test
    fun theSettingsDecideHowLongAStopIs() = runTest {
        settings.set(SettingKeys.PINS_MIN_STOP_MINUTES, 30)
        record { stay(20).drive(10).stay(20) }
        assertParked()

        record { stay(15) }
        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun switchingOffTheMergingOnTheMapChangesNothing() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        record { stay(20).drive(10).stay(20) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aFailureIsLoggedAndNotThrown() = runTest {
        val errors = mutableListOf<Throwable>()
        record { stay(20).drive(10) }
        val broken = object : LocRepository by locs {
            override fun observeBetween(window: TimeWindow) = error("disk full")
        }

        keeper(broken, errors).onTrackingStopped()

        assertEquals(listOf("disk full"), errors.map { it.message })
    }
}
