package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.Trip
import com.bagelorb.dudepark.domain.pins.assignTrip
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** The user says what a trip was with, and then merges an activity period; the car begins at km 0. */
@Category(TestKind.Logic::class)
class MergeAfterCorrectionTest {
    private val myCar = Vehicle(9, Transport.VEHICLE, 0, "Red car")
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val pins = FakeParkPinRepository()
    private val corrections = FakeClassCorrectionRepository()
    private val log = SimulatedLog()
    private val clock = TestClock(log.now)
    private val keeper = testParkPinKeeper(locs, estimates, pins, clock = clock, corrections = corrections)

    private suspend fun record(block: SimulatedLog.() -> Unit) {
        pins.addPin(ParkPin(100, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), Transport.VEHICLE, 0, vehicle = myCar))
        log.block()
        log.estimates.forEach { estimates.save(it) }
        log.locs.forEach { locs.save(it) }
        clock.advance(Duration.between(clock.instant(), log.now))
        keeper.lookSoon()
    }

    private fun kmOf(pin: ParkPin) = Math.round((pin.longitude - SimulatedLog.longitudeOf(0.0)) / SimulatedLog.longitudeOf(100.0).minus(SimulatedLog.longitudeOf(0.0))) / 10.0

    /** What is parked where, with whether it is my car. */
    private fun parked() = pins.parked.map { Triple(it.transport, kmOf(it), it.vehicle?.id == myCar.id) }

    /** The user says that the ten minutes' drive that ended at [km] was with [vehicle]. */
    private suspend fun sayDriveTo(km: Double, vehicle: Vehicle?) {
        val end = pins.stored.last { it.transport == Transport.VEHICLE && kmOf(it) == km }
        val start = Place(SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(1000 * km - 6000))
        val trip = Trip(
            Transport.VEHICLE, listOf(start), end.timeMillis - 600_000, Place(end.latitude, end.longitude), end.timeMillis, ended = true,
        )
        val after = assignTrip(pins.stored, trip, vehicle, testParkPinRules, clock.millis())
        val before = pins.stored.filter { pin -> after.any { it.id == pin.id } }
        assertNotNull(pins.replace(before, after, pins.stored.map { it.id }.toSet()))
    }

    /** Only the first drive, and first wrongly. */
    private suspend fun correctTheFirstDrive() {
        sayDriveTo(6.0, null)
        sayDriveTo(6.0, myCar)
    }

    private suspend fun merge(fromMinute: Int, toMinute: Int, into: ActivityClass) {
        val start = log.locs.first().time.toEpochMilli()
        val correction = corrections.add(start + fromMinute * 60_000L, start + toMinute * 60_000L, into)
        keeper.onClassesChanged(correction.startMillis)
    }

    @Test
    fun aDriveMergedIntoBicycleBringsTheCarBack() = runTest {
        record { stay(20).drive(10).stay(60).drive(10).stay(60) }
        correctTheFirstDrive()
        assertEquals(listOf(Triple(Transport.VEHICLE, 12.0, true)), parked())

        merge(89, 100, ActivityClass.BICYCLE)

        assertEquals(listOf(Triple(Transport.VEHICLE, 6.0, true), Triple(Transport.BICYCLE, 12.0, false)), parked())
    }

    @Test
    fun aBicycleRideMergedIntoTheDriveAfterItMovesTheCar() = runTest {
        record { stay(20).drive(10).stay(60).cycle(10).drive(10).stay(60) }
        correctTheFirstDrive()

        merge(89, 100, ActivityClass.VEHICLE)

        assertEquals(listOf(Triple(Transport.VEHICLE, 14.5, true)), parked())
    }

    @Test
    fun theWayBackMergedIntoBicycleAfterAnUnassignedWayOutLeavesTheCarAtHome() = runTest {
        record { stay(20).drive(10).stay(60).drive(10, -600.0).stay(60) }
        sayDriveTo(6.0, null)
        val home = Triple(Transport.VEHICLE, 0.0, true)
        assertEquals(home, parked().last())

        merge(89, 100, ActivityClass.BICYCLE)

        assertEquals(listOf(home), parked().filter { it.third })
    }

    @Test
    fun aMergeBeforeTheCorrectionsLeavesTheCarAtHomeToo() = runTest {
        record { stay(20).drive(10).stay(60).drive(10, -600.0).stay(60).drive(10).stay(60) }

        merge(19, 31, ActivityClass.BICYCLE)
        sayDriveTo(0.0, null)
        sayDriveTo(6.0, null)

        assertEquals(listOf(Triple(Transport.VEHICLE, 0.0, true)), parked().filter { it.third })
    }

    @Test
    fun whatTheUserSaidOfALaterTripStays() = runTest {
        record { stay(20).drive(10).stay(60).drive(10).stay(60) }
        sayDriveTo(12.0, null)
        val said = listOf(Triple(Transport.VEHICLE, 6.0, true), Triple(Transport.VEHICLE, 12.0, false))
        assertEquals(said, parked())

        merge(19, 31, ActivityClass.VEHICLE)

        assertEquals(said, parked())
        assertEquals(null, pins.parked.last().trackedVehicle)
    }
}
