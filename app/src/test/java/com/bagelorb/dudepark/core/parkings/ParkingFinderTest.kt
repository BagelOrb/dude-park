package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.parkings.LastTrip
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Over a day in which a drive ends 6 km east, a second one 12 km east and a walk follows. */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class ParkingFinderTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val marks = FakeParkingMarkRepository()
    private val pins = FakeParkPinRepository()
    private val log = SimulatedLog().apply { stay(20).drive(10).stay(20).drive(10).walk(5).stay(30) }

    private fun finder(settings: Map<String, Any?> = emptyMap(), clock: TestClock = TestClock(log.now)) = ParkingFinder(
        OwnData(locs, estimates, marks, testSettingsRepository(overrides = settings), FakeClassCorrectionRepository()), pins, FakeVehicleRepository(), clock, Dispatchers.Unconfined,
    )

    private suspend fun record(log: SimulatedLog = this.log) {
        log.locs.forEach { locs.save(it) }
        log.estimates.forEach { estimates.save(it) }
    }

    private fun place(east: Double) = Place(SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east))

    private fun pin(id: Long, east: Double) = place(east).let { ParkPin(id, log.now.toEpochMilli(), it.latitude, it.longitude, Transport.VEHICLE, 0) }

    private fun assertNear(east: Double, parking: Parking) = assertTrue("$parking", metersBetween(place(east), parking.place) < 100)

    @Test
    fun theOtherParkingsAreWhereTheDrivesEndedNewestFirst() = runTest {
        record()

        val others = finder().others().first()

        assertEquals(2, others.size)
        assertNear(12_000.0, others[0])
        assertNear(6_000.0, others[1])
    }

    @Test
    fun theShownParkingIsNotAmongTheOthers() = runTest {
        record()
        pins.addPin(pin(1, 12_000.0))
        val finder = finder()

        val others = finder.others(shown = finder.current.first().guesses.single()).first()

        assertNear(6_000.0, others.single())
    }

    @Test
    fun theOthersGoBackAsFarAsTheSettingSays() = runTest {
        record()

        val others = finder(mapOf("pins.candidateHours" to 1)).others().first()

        assertNear(12_000.0, others.single())
    }

    @Test
    fun theLastTripToAParkingTellsWhenItWasAndItsWay() = runTest {
        record()
        val finder = finder()
        val (second, first) = finder.others().first()

        val trip = checkNotNull(finder.lastTrip(second))

        assertEquals(10.0, (trip.endMillis - trip.startMillis) / 60_000.0, 1.0)
        assertEquals(6_000.0, trip.way.zipWithNext(::metersBetween).sum(), 700.0)
        assertTrue(metersBetween(place(6_000.0), trip.way.first()) < 700)
        assertTrue(metersBetween(place(12_000.0), trip.way.last()) < 100)
        assertEquals(first.timeMillis, finder.lastTrip(first)?.endMillis)
    }

    @Test
    fun aParkingWithoutARecordedTripHasNoLastTrip() = runTest {
        record()
        val parking = finder().others().first().first()

        assertNull(finder().lastTrip(parking.copy(transport = Transport.BICYCLE)))
        assertNull(finder().lastTrip(parking.copy(timeMillis = parking.timeMillis - 86_400_000)))
        assertNull(finder().lastTrip(parking.copy(transport = null)))
    }

    /** The car that stood 6 km east since the first drive, which left again for the second one. */
    private fun leftPin(id: Long = 1) = pin(id, 6_000.0).copy(
        timeMillis = minute(30), vehicle = car, removal = PinRemoval(minute(50), PinRemoval.By.TRIP),
    )

    private val car = Vehicle(1, Transport.VEHICLE, 0, "Car")

    /** The first drive ends in minute 30, the second one begins in minute 50. */
    private fun minute(number: Long) = log.locs.first().time.plus(Duration.ofMinutes(number - 1)).toEpochMilli()

    private suspend fun parkingOf(finder: ParkingFinder, id: Long = 1) = checkNotNull(finder.parking(ParkingSource.Pin(id)).first())

    @Test
    fun aVehicleThatIsUnderWayHasTheTripFromItsParkingToTheNewestLoc() = runTest {
        val driving = SimulatedLog().apply { stay(20).drive(10).stay(20).drive(5) }
        record(driving)
        pins.addPin(leftPin())
        val clock = TestClock(driving.now)
        val finder = finder(clock = clock)
        val trips = mutableListOf<LastTrip?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { finder.trip(parkingOf(finder)).collect { trips += it } }

        val trip = checkNotNull(trips.last())
        assertTrue(trip.isUnderWay)
        assertEquals(place(6_000.0), trip.way.first())
        assertTrue(metersBetween(place(9_000.0), trip.way.last()) < 100)
        assertEquals(3_000.0, trip.way.zipWithNext(::metersBetween).sum(), 200.0)

        val before = driving.locs.size
        driving.drive(2)
        clock.advance(Duration.ofMinutes(2))
        driving.locs.drop(before).forEach { locs.save(it) }
        assertTrue("it grows", metersBetween(place(10_200.0), checkNotNull(trips.last()).way.last()) < 100)
    }

    @Test
    fun aTripThatIsOverIsNotUnderWay() = runTest {
        record()
        pins.addPin(leftPin())
        val finder = finder()

        val trip = checkNotNull(finder.trip(parkingOf(finder)).first())

        assertFalse(trip.isUnderWay)
        assertTrue(metersBetween(place(12_000.0), trip.way.last()) < 100)
    }

    @Test
    fun aParkingThatIsNotTheLastOfItsVehicleKeepsTheTripThatEndedThere() = runTest {
        record()
        pins.addPin(leftPin())
        pins.addPin(pin(2, 12_000.0).copy(vehicle = car))
        val finder = finder()

        val trip = checkNotNull(finder.trip(parkingOf(finder)).first())

        assertTrue(metersBetween(place(6_000.0), trip.way.last()) < 100)
    }

    @Test
    fun aParkingThatAnotherTripArrivedAtKeepsItsOwnTrip() = runTest {
        record()
        // The second drive ended beside it and took its pin then.
        pins.addPin(leftPin().copy(removal = PinRemoval(minute(60), PinRemoval.By.TRIP)))
        val finder = finder()

        assertTrue(metersBetween(place(6_000.0), checkNotNull(finder.trip(parkingOf(finder)).first()).way.last()) < 100)
    }

    @Test
    fun aParkingWhereTrackingWasStoppedOnTheWayHasTheRestOfTheDrive() = runTest {
        record()
        pins.addPin(leftPin().copy(timeMillis = minute(55), longitude = place(9_000.0).longitude, removal = PinRemoval(minute(57), PinRemoval.By.TRIP)))
        val finder = finder()

        val trip = checkNotNull(finder.trip(parkingOf(finder)).first())

        assertEquals(minute(55), trip.startMillis)
        assertEquals(3_000.0, trip.way.zipWithNext(::metersBetween).sum(), 200.0)
    }

    @Test
    fun theLogIsNoLongerFollowedWhenTheTripMustBeOver() = runTest {
        record()
        pins.addPin(leftPin())
        val clock = TestClock(log.now)
        val finder = finder(clock = clock)
        clock.advance(Duration.ofDays(2))

        val trips = mutableListOf<LastTrip?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { finder.trip(parkingOf(finder)).collect { trips += it } }
        val readBefore = locs.windowsRead
        locs.save(log.locs.last().copy(time = clock.instant()))

        assertTrue(metersBetween(place(12_000.0), checkNotNull(trips.single()).way.last()) < 100)
        assertEquals(readBefore, locs.windowsRead)
    }

    @Test
    fun aVehicleWhoseTripIsNotInTheLogHasTheOneThatEndedAtItsParking() = runTest {
        record()
        pins.addPin(leftPin().copy(removal = PinRemoval(minute(40), PinRemoval.By.TRIP)))
        val finder = finder()

        assertTrue(metersBetween(place(6_000.0), checkNotNull(finder.trip(parkingOf(finder)).first()).way.last()) < 100)
    }

    @Test
    fun aParkingIsFoundByItsSourceUntilItIsGone() = runTest {
        marks.addMark(ParkingMark(4, 1_000, 52.0, 5.0, null, 1_000))
        val finder = finder()

        assertEquals(1_000L, finder.parking(ParkingSource.Mark(4)).first()?.timeMillis)
        marks.delete(4)
        assertNull(finder.parking(ParkingSource.Mark(4)).first())
        val ride = ParkingSource.RideEnd(Transport.BICYCLE, 5, place(1.0))
        assertEquals(ride, finder.parking(ride).first()?.source)
    }
}
