package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSpotPhotoRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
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
class SpotActionsTest {
    private val marks = FakeParkingMarkRepository { 900 }
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles)
    private val photos = FakeSpotPhotoRepository()
    private val clock = TestClock(Instant.ofEpochMilli(900))
    private var edits = 0
    private val actions =
        StoredSpotActions(VehicleActions(vehicles, pins, { testParkPinRules }, clock) { edits++ }, marks, pins, photos) { edits++ }
    private val guessSpot = ParkingSpot(SpotSource.Pin(7), 100, Place(52.0, 5.0), Transport.VEHICLE)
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

        val undo = checkNotNull(actions.confirm(car, guessSpot))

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
        val spot = ParkingSpot(SpotSource.Mark(3), 100, Place(52.0, 5.0), null, note = "level 2")

        val undo = checkNotNull(actions.confirm(Vehicle(0, Transport.VEHICLE, 900), spot))

        val pin = pins.stored.single()
        assertEquals("level 2" to photo, pin.note to photos.stored[Photographed.Pin(pin.id)])
        actions.undo(undo)
        assertEquals(setOf<Photographed>(Photographed.Mark(3)), photos.stored.keys)
        assertEquals(listOf(mark), allMarks())
    }

    @Test
    fun aDeletedMarkComesBackExactlyAsItWas() = runTest {
        val mark = ParkingMark(3, 100, 52.0, 5.0, "level 2", 60)
        marks.addMark(mark)

        val undo = checkNotNull(actions.remove(ParkingSpot(SpotSource.Mark(3), 100, Place(52.0, 5.0), null)))
        assertEquals(emptyList<ParkingMark>(), allMarks())
        actions.undo(undo)

        assertEquals(listOf(mark), allMarks())
    }

    @Test
    fun aCarThatIsNotThereAnyMoreCannotBeParked() = runTest {
        addGuess()

        assertNull(actions.confirm(Vehicle(5, Transport.VEHICLE, 0), guessSpot))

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

    @Test
    fun whatIsAlreadyGoneChangesNothing() = runTest {
        addGuess()
        pins.remove(7)

        assertNull(actions.remove(guessSpot))
        assertEquals(0, edits)
    }
}
