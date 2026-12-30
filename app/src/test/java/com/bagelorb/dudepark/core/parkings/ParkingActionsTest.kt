package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeParkingPhotoRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ParkingActionsTest {
    private val marks = FakeParkingMarkRepository { 900 }
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles)
    private val photos = FakeParkingPhotoRepository()
    private val clock = TestClock(Instant.ofEpochMilli(900))
    private var edits = 0
    private val actions =
        StoredParkingActions(VehicleActions(vehicles, pins, { testParkPinRules }, clock) { edits++ }, pins, photos, ParkingDetails(pins, marks, photos) { edits++ }) { edits++ }
    private val guessParking = Parking(ParkingSource.Pin(7), 100, Place(52.0, 5.0), Transport.VEHICLE)
    private val photo = Picture(byteArrayOf(1))

    private fun addGuess() = pins.addPin(ParkPin(7, 100, 52.0, 5.0, Transport.VEHICLE, 0))

    private suspend fun allMarks() = marks.observeBetween(TimeWindow(null, null)).first()

    private suspend fun addCar(name: String = "Red car") = vehicles.add(Vehicle(0, Transport.VEHICLE, 0, name)).let { vehicles.stored.last() }

    @Test
    fun aNewVehicleStandsWhereTheUserSaysAndUndoForgetsItAgain() = runTest {
        val undo = checkNotNull(actions.parkedAt(Vehicle(0, Transport.BICYCLE, 900), Place(52.1, 5.1), 900))

        val pin = pins.stored.single()
        assertEquals(listOf<Any?>(52.1, 5.1, 900L, true, true), listOf(pin.latitude, pin.longitude, pin.timeMillis, pin.isSet, pin.vehicle?.isTracked))
        assertEquals(pin.id, undo.placedPin)

        assertTrue(actions.undo(undo))
        assertEquals(emptyList<ParkPin>() to emptyList<Vehicle>(), pins.stored to vehicles.stored)
    }

    @Test
    fun aParkingThatIsMovedKeepsItsTimeAndUndoPutsItBack() = runTest {
        addGuess()

        val undo = checkNotNull(actions.move(guessParking, Place(52.1, 5.1)))
        assertEquals("backed up", 1, edits)
        assertEquals(listOf(52.1 to 100L), pins.stored.map { it.movedTo?.latitude to it.timeMillis })

        assertTrue(actions.undo(undo))
        assertEquals(listOf(null to 100L), pins.stored.map { it.movedTo?.latitude to it.timeMillis })
        assertTrue("backed up again", edits > 1)
        assertNull("a guess again", pins.stored.single().trackedVehicle)
        assertNull("gone meanwhile", actions.move(guessParking.copy(source = ParkingSource.Pin(9)), Place(52.1, 5.1)))
    }

    @Test
    fun aMoveIsNotTakenBackWhenThePinHasChangedSince() = runTest {
        addGuess()
        val undo = checkNotNull(actions.move(guessParking, Place(52.1, 5.1)))

        pins.remove(7)

        assertFalse(actions.undo(undo))
        assertEquals(52.1, pins.stored.single().movedTo?.latitude)
    }

    @Test
    fun aMarkThatIsMovedGoesBackToo() = runTest {
        val mark = checkNotNull(marks.add(100, LatLon(52.0, 5.0), null))
        val parking = Parking(ParkingSource.Mark(mark.id), 100, Place(52.0, 5.0), null)

        val undo = checkNotNull(actions.move(parking, Place(52.1, 5.1)))
        assertEquals(listOf(52.1), allMarks().map { it.latitude })

        assertTrue(actions.undo(undo))
        assertEquals(listOf(52.0), allMarks().map { it.latitude })
    }

    @Test
    fun aCarStandsAtOnePlaceAndUndoBringsBackTheOther() = runTest {
        val car = addCar()
        pins.addPin(ParkPin(1, 100, 52.0, 5.0, Transport.VEHICLE, 0, vehicle = car))

        val undo = checkNotNull(actions.parkedAt(car, Place(52.1, 5.1), 900))

        assertEquals(listOf(52.1), pins.parked.map { it.latitude })
        assertEquals("nobody parked it there", PinRemoval(900, PinRemoval.By.USER), pins.stored.first { it.id == 1L }.removal)
        actions.undo(undo)
        assertEquals(listOf(1L), pins.stored.map { it.id })
        assertEquals(1, pins.parked.size)
    }

    @Test
    fun aGuessThatIsConfirmedBecomesThePinOfTheCarWithItsNoteAndPhoto() = runTest {
        addGuess()
        pins.setNote(7, "level 2")
        photos.set(Photographed.Pin(7), photo)
        val car = addCar()

        val undo = checkNotNull(actions.confirm(car, guessParking))

        assertEquals(listOf(7L to car), pins.stored.map { it.id to it.vehicle })
        assertEquals("level 2" to photo, pins.stored.single().note to photos.stored[Photographed.Pin(7)])
        actions.undo(undo)
        assertEquals(null, pins.stored.single().trackedVehicle)
        assertEquals("a photo from before stays", photo, photos.stored[Photographed.Pin(7)])
    }

    @Test
    fun aConfirmedMarkGivesItsNoteAndPhotoToThePinAndStays() = runTest {
        val mark = ParkingMark(3, 100, 52.0, 5.0, "level 2", 60)
        marks.addMark(mark)
        photos.set(Photographed.Mark(3), photo)
        val parking = Parking(ParkingSource.Mark(3), 100, Place(52.0, 5.0), null, note = "level 2")

        val undo = checkNotNull(actions.confirm(Vehicle(0, Transport.VEHICLE, 900), parking))

        val pin = pins.stored.single()
        assertEquals("level 2" to photo, pin.note to photos.stored[Photographed.Pin(pin.id)])
        actions.undo(undo)
        assertEquals(setOf<Photographed>(Photographed.Mark(3)), photos.stored.keys)
        assertEquals(listOf(mark), allMarks())
    }

    @Test
    fun aCarThatIsNotThereAnyMoreCannotBeParked() = runTest {
        addGuess()

        assertNull(actions.confirm(Vehicle(5, Transport.VEHICLE, 0), guessParking))

        assertEquals(1, pins.parked.size)
        assertEquals(0, edits)
    }

    @Test
    fun undoIsTooLateOnceATripHasTakenThePin() = runTest {
        val undo = checkNotNull(actions.parkedAt(Vehicle(0, Transport.VEHICLE, 900), Place(52.1, 5.1), 900))
        pins.apply(PinChanges(mapOf(1L to 2000L), emptySet(), emptyList()))

        assertFalse(actions.undo(undo))
        assertEquals(1, pins.stored.size)
    }
}
