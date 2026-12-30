package com.bagelorb.dudepark.domain.parkings

import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.parkPinRulesOf
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.TrackPiece
import com.bagelorb.dudepark.domain.detection.TrackPoint
import com.bagelorb.dudepark.domain.pins.Place
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class OtherParkingsTest {
    private val rules = parkPinRulesOf(testSettingsRepository().settings.value)
    private val minute = 60_000L

    private fun place(n: Int) = Place(52.0 + n / 100.0, 5.0)

    private fun single(minute: Int, at: Int) = TrackPoint.Single(
        Loc(place(at).latitude, 5.0, 8f, null, null, null, time(minute), "fused", null),
    )

    private fun time(minute: Int) = Instant.ofEpochMilli(minute * this.minute)

    private fun stop(from: Int, to: Int, at: Int) = TrackPoint.Stationary(place(at).latitude, 5.0, time(from), time(to), 10, 3f)

    private fun ends(points: List<TrackPoint>, vararg classes: ActivityClass?) = rideEnds(points, classes.map { TrackPiece(null, it) }, rules)

    @Test
    fun aRideEndsWhereAnotherActivityBeginsAndItsStayIsTheTimeNear() {
        val points = listOf(single(0, 0), single(1, 1), stop(2, 8, 2), single(9, 3), single(10, 4))
        val ends = ends(points, ActivityClass.VEHICLE, ActivityClass.VEHICLE, ActivityClass.ON_FOOT, ActivityClass.ON_FOOT)

        assertEquals(listOf(ParkingSource.RideEnd(Transport.VEHICLE, 2 * minute, place(2).copy(accuracyMeters = 3f))), ends.map { it.source })
        assertEquals(Duration.ofMinutes(6), ends.single().stayed)
    }

    @Test
    fun aRideCanEndInARecordingGap() {
        val points = listOf(single(0, 0), single(1, 1), single(90, 5))

        assertEquals(listOf(place(1).copy(accuracyMeters = 8f)), ends(points, ActivityClass.BICYCLE, null).map { it.place })
    }

    @Test
    fun aRideThatGoesOnAtTheEndOfTheTrackHasNotEndedButOneThatStandsStillMayHave() {
        assertEquals(emptyList<Parking>(), ends(listOf(single(0, 0), single(1, 1)), ActivityClass.VEHICLE))
        assertEquals(1, ends(listOf(single(0, 0), stop(1, 7, 1)), ActivityClass.VEHICLE).size)
    }

    @Test
    fun aLongStopWithinADriveCanBeAParkingAndATrafficLightCannot() {
        val drive = arrayOf<ActivityClass?>(ActivityClass.VEHICLE, ActivityClass.VEHICLE)

        assertEquals(listOf(place(1).copy(accuracyMeters = 3f)), ends(listOf(single(0, 0), stop(1, 20, 1), single(21, 2)), *drive).map { it.place })
        assertEquals(emptyList<Parking>(), ends(listOf(single(0, 0), stop(1, 3, 1), single(4, 2)), *drive))
    }

    private fun pin(id: Long, minute: Int, at: Int, removal: PinRemoval? = null) =
        ParkPin(id, minute * this.minute, place(at).latitude, 5.0, Transport.VEHICLE, 0, removal)

    private fun mark(id: Long, minute: Int, at: Int) = ParkingMark(id, minute * this.minute, place(at).latitude, 5.0, null, 0)

    private fun ride(minute: Int, at: Int) = ParkingSource.RideEnd(Transport.VEHICLE, minute * this.minute, place(at))
        .let { Parking(it, it.timeMillis, it.place, it.transport, stayed = Duration.ZERO) }

    private fun others(
        shown: Parking? = null,
        known: List<Parking> = emptyList(),
        pins: List<ParkPin> = emptyList(),
        marks: List<ParkingMark> = emptyList(),
        rides: List<Parking> = emptyList(),
        sinceMinute: Int = 0,
        guessesSinceMinute: Int = 0,
    ) = otherParkings(shown, known, pins, marks, rides, rules, OfferedSince(sinceMinute * minute, guessesSinceMinute * minute)).map { it.source }

    @Test
    fun theOthersAreNewestFirstWithoutTheShownPlace() {
        val rides = listOf(ride(10, 1), ride(20, 2), ride(30, 3))

        assertEquals(listOf(rides[1].source, rides[0].source), others(shown = ride(99, 3), rides = rides))
    }

    @Test
    fun onePlaceIsOfferedOnceAsTheMostTrustedSource() {
        assertEquals(listOf(ParkingSource.Mark(7)), others(pins = listOf(pin(1, 20, 1)), marks = listOf(mark(7, 10, 1)), rides = listOf(ride(30, 1))))
        assertEquals(listOf(ParkingSource.Pin(1)), others(pins = listOf(pin(1, 20, 1)), rides = listOf(ride(30, 1))))
    }

    @Test
    fun onlyAPinThatIsStillThereMayBeOld() {
        val pins = listOf(pin(1, 1, 1), pin(2, 2, 2, PinRemoval(5, PinRemoval.By.TRIP)))

        assertEquals(listOf(ParkingSource.Pin(1)), others(pins = pins, marks = listOf(mark(3, 3, 3)), rides = listOf(ride(4, 4)), sinceMinute = 10))
    }

    private val car = Vehicle(1, Transport.VEHICLE, 0)

    @Test
    fun whereATripTookAVehicleJustNowIsOfferedHoweverLongItStoodThere() {
        val left = pin(1, 1, 1, PinRemoval(12 * minute, PinRemoval.By.TRIP)).copy(vehicle = car)

        assertEquals(listOf(ParkingSource.Pin(1)), others(pins = listOf(left), sinceMinute = 10))
        assertEquals("long ago", emptyList<ParkingSource>(), others(pins = listOf(left), sinceMinute = 13))
        assertEquals("a guess", emptyList<ParkingSource>(), others(pins = listOf(left.copy(vehicle = null)), sinceMinute = 10))
        val removed = left.copy(removal = PinRemoval(12 * minute, PinRemoval.By.CORRECTION), vehicle = car.copy(name = "Rental", isTracked = false))
        assertEquals("a removed vehicle", emptyList<ParkingSource>(), others(pins = listOf(removed), sinceMinute = 10))
    }

    @Test
    fun aRideBackToWhereAVehicleHadLeftGoesBeforeItsOldPinThere() {
        val left = pin(1, 1, 1, PinRemoval(12 * minute, PinRemoval.By.TRIP)).copy(vehicle = car)

        assertEquals(listOf(ride(20, 1).source), others(pins = listOf(left), rides = listOf(ride(20, 1)), sinceMinute = 10))
        assertEquals("its own ride", listOf(ParkingSource.Pin(1)), others(pins = listOf(left), rides = listOf(ride(1, 1)), sinceMinute = 0))
        val cycled = ride(20, 1).copy(transport = Transport.BICYCLE)
        assertEquals("by bicycle", listOf(ParkingSource.Pin(1)), others(pins = listOf(left), rides = listOf(cycled), sinceMinute = 10))
    }

    private fun knownAt(pin: ParkPin) = listOf(checkNotNull(pin.toParking()))

    /** Two cars at home: I came back in the other one. */
    @Test
    fun aRideToWhereAnotherVehicleStandsIsOfferedButNotThatVehicleItself() {
        val other = pin(1, 20, 1).copy(vehicle = car)
        val itsRide = ride(20, 1)

        assertEquals(listOf(ride(60, 1).source), others(known = knownAt(other), pins = listOf(other), rides = listOf(itsRide, ride(60, 1))))
        val guess = pin(2, 60, 1)
        assertEquals(listOf(ParkingSource.Pin(2)), others(known = knownAt(other), pins = listOf(other, guess), rides = listOf(itsRide, ride(60, 1))))
        assertEquals("came first", listOf(ride(5, 1).source), others(known = knownAt(other), pins = listOf(other), rides = listOf(ride(5, 1), itsRide)))
    }

    @Test
    fun whereAnotherVehicleStoodBeforeInTheSamePlaceIsNotOffered() {
        val before = pin(1, 5, 1, PinRemoval(10 * minute, PinRemoval.By.TRIP)).copy(vehicle = car)
        val other = pin(2, 20, 1).copy(vehicle = car)

        assertEquals(emptyList<ParkingSource>(), others(known = knownAt(other), pins = listOf(before, other), rides = listOf(ride(5, 1), ride(20, 1))))
    }

    @Test
    fun aRideToTheParkingMarkOnHomeIsOfferedButNoMarkThere() {
        val marks = listOf(mark(7, 10, 1), mark(8, 20, 1))

        assertEquals(listOf(ride(30, 1).source), others(known = listOf(marks[1].toParking()), marks = marks, rides = listOf(ride(30, 1))))
    }

    @Test
    fun anOldGuessIsNotOfferedButMyCarIsHoweverLongItStands() {
        val pins = listOf(pin(1, 1, 1), pin(2, 2, 2).copy(vehicle = Vehicle(1, Transport.VEHICLE, 0)), pin(3, 6, 3))

        assertEquals(listOf(ParkingSource.Pin(3), ParkingSource.Pin(2)), others(pins = pins, sinceMinute = 10, guessesSinceMinute = 5))
    }

    @Test
    fun whatTheUserRemovedIsNotOfferedAgainButALaterRideToThatPlaceIs() {
        val removed = pin(1, 20, 1, PinRemoval(5, PinRemoval.By.USER))

        assertEquals(emptyList<ParkingSource>(), others(pins = listOf(removed), rides = listOf(ride(21, 1))))
        assertEquals(listOf(ride(60, 1).source), others(pins = listOf(removed), rides = listOf(ride(60, 1))))
    }

    @Test
    fun aPinTheKeeperTookBackIsNotOffered() {
        assertEquals(emptyList<ParkingSource>(), others(pins = listOf(pin(1, 20, 1, PinRemoval(20 * minute, PinRemoval.By.TRIP)))))
    }

    @Test
    fun ofAPlaceMarkedTwiceForTheSameMomentTheMarkMadeLastIsOffered() {
        assertEquals(listOf(ParkingSource.Mark(8)), others(marks = listOf(mark(7, 10, 1), mark(8, 10, 1).copy(createdMillis = 5))))
    }
}
