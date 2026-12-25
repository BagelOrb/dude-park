package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeSpotPhotoRepository
import com.bagelorb.dudepark.core.testing.NoParkingMarks
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpotActionsTest {
    private val marks = FakeParkingMarkRepository { 900 }
    private val pins = FakeParkPinRepository().apply { addPin(ParkPin(7, 100, 52.0, 5.0, Transport.VEHICLE, 0)) }
    private val photos = FakeSpotPhotoRepository()
    private var edits = 0
    private val actions = StoredSpotActions(marks, pins, photos) { edits++ }
    private val pinSpot = ParkingSpot(SpotSource.Pin(7), 100, Place(52.0, 5.0), Transport.VEHICLE)

    private suspend fun allMarks() = marks.observeBetween(TimeWindow(null, null)).first()

    @Test
    fun aCorrectionMarksTheRightPlaceAndRemovesTheWrongPin() = runTest {
        val undo = checkNotNull(actions.parkedAt(Place(52.1, 5.1), 50, instead = pinSpot))

        assertEquals(listOf(Triple(50L, 52.1, 5.1)), allMarks().map { Triple(it.timeMillis, it.latitude, it.longitude) })
        assertEquals(emptyList<ParkPin>(), pins.parked)

        actions.undo(undo)

        assertEquals(emptyList<ParkingMark>(), allMarks())
        assertEquals(listOf(7L), pins.parked.map { it.id })
        assertEquals(2, edits)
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
    fun aConfirmedSpotKeepsItsNoteAndPhotoAlsoWhenThatIsUndone() = runTest {
        val photo = Picture(byteArrayOf(1))
        val mark = ParkingMark(3, 100, 52.0, 5.0, "level 2", 60)
        marks.addMark(mark)
        photos.set(Photographed.Mark(3), photo)

        val undo = checkNotNull(actions.confirm(ParkingSpot(SpotSource.Mark(3), 100, Place(52.0, 5.0), null, note = "level 2"), instead = null))
        val again = allMarks().single()
        assertEquals("level 2" to photo, again.note to photos.stored[Photographed.Mark(again.id)])
        actions.undo(undo)

        assertEquals(mark to photo, allMarks().single() to photos.stored[Photographed.Mark(3)])
    }

    @Test
    fun aConfirmedPinGivesItsNoteAndPhotoToTheMark() = runTest {
        photos.set(Photographed.Pin(7), Picture(byteArrayOf(1)))

        actions.confirm(pinSpot.copy(note = "level 2"), instead = null)

        val mark = allMarks().single()
        assertEquals("level 2" to Picture(byteArrayOf(1)), mark.note to photos.stored[Photographed.Mark(mark.id)])
    }

    @Test
    fun whenTheMarkCannotBeStoredThePinStays() = runTest {
        assertNull(StoredSpotActions(NoParkingMarks, pins, photos) { edits++ }.parkedAt(Place(52.1, 5.1), 50, instead = pinSpot))

        assertEquals(1, pins.parked.size)
        assertEquals(0, edits)
    }

    @Test
    fun whatIsAlreadyGoneChangesNothing() = runTest {
        pins.remove(7)

        assertNull(actions.remove(pinSpot))
        assertEquals(0, edits)
    }

    @Test
    fun confirmingAnOlderMarkMakesItAgainInsteadOfTwice() = runTest {
        val mark = ParkingMark(3, 50, 52.1, 5.1, "level 2", 60)
        marks.addMark(mark)

        val undo = checkNotNull(actions.confirm(ParkingSpot(SpotSource.Mark(3), 50, Place(52.1, 5.1), null), instead = pinSpot))

        assertEquals(listOf(mark.copy(id = 4, createdMillis = 900)), allMarks())
        assertEquals(emptyList<ParkPin>(), pins.parked)
        actions.undo(undo)
        assertEquals(listOf(mark), allMarks())
        assertEquals(1, pins.parked.size)
    }

    @Test
    fun aCorrectionLeavesAnEarlierMarkInTheHistory() = runTest {
        val mark = ParkingMark(3, 50, 52.1, 5.1, "level 2", 60)
        marks.addMark(mark)

        actions.parkedAt(Place(52.2, 5.2), 80, instead = ParkingSpot(SpotSource.Mark(3), 50, Place(52.1, 5.1), null))

        assertEquals(listOf(mark, ParkingMark(4, 80, 52.2, 5.2, null, 900)), allMarks())
    }
}
