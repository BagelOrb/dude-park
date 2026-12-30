package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Picture
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import com.bagelorb.dudepark.domain.pins.NewPin
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import java.time.Duration
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class VehicleActionsTest {
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles).apply {
        addPin(ParkPin(7, 100, 52.0, 5.0, Transport.BICYCLE, 0))
        addPin(ParkPin(8, 200, 52.0, 5.0, Transport.BICYCLE, 0))
    }
    private val clock = TestClock()
    private var edits = 0
    private val actions = VehicleActions(vehicles, pins, { testParkPinRules }, clock) { edits++ }

    @Test
    fun theFirstWordAboutAPinTracksItsVehicleAndLaterOnesChangeIt() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(color = "red") }

        val bike = Vehicle(1, Transport.BICYCLE, 100, name = "Gazelle", color = "red")
        assertEquals(listOf(bike), vehicles.stored.filter { it.isTracked })
        assertEquals("no trip connects the two", listOf(bike, null), pins.stored.map { it.trackedVehicle })
        assertEquals(2, edits)
    }

    /** Driven from [car] to [driven] and on to a third place, where it stands now; nothing was ever said about it. */
    private fun driveOn() {
        pins.addPin(car)
        pins.addPin(driven.copy(removal = PinRemoval(250, PinRemoval.By.TRIP)))
        pins.addPin(ParkPin(3, 300, 53.0, 5.0, Transport.VEHICLE, 0))
    }

    private fun carNames() = pins.stored.filter { it.transport == Transport.VEHICLE }.map { it.vehicle?.name }

    @Test
    fun aNameIsThatOfTheVehicleOnAllItsParkings() = runTest {
        driveOn()

        actions.edit(3) { it.copy(name = "Volvo") }
        assertEquals(listOf("Volvo", "Volvo", "Volvo"), carNames())

        actions.edit(1) { it.copy(name = "V60") }
        assertEquals("said at an old parking", listOf("V60", "V60", "V60"), carNames())
    }

    @Test
    fun ofTwoFirstWordsAtOnceNoneIsLost() = runTest {
        launch { actions.edit(7) { it.copy(name = "Gazelle") } }
        launch { actions.edit(7) { it.copy(color = "red") } }
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("Gazelle" to "red"), vehicles.stored.filter { it.isTracked }.map { it.name to it.color })
    }

    @Test
    fun nothingNewOrNoPinChangesNothing() = runTest {
        actions.edit(9) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(name = "Gazelle") }

        assertEquals(1, vehicles.stored.count { it.isTracked })
        assertEquals(1, edits)
    }

    private val tracked get() = vehicles.stored.filter { it.isTracked }

    private val car = ParkPin(1, 100, 52.0, 5.0, Transport.VEHICLE, 0, PinRemoval(150, PinRemoval.By.TRIP))
    private val driven = ParkPin(2, 200, 52.5, 5.0, Transport.VEHICLE, 0)

    @Test
    fun aSwapStoresTheVehiclesItMadeAndUndoTakesAllBack() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        pins.linkVehicles(500.0)
        pins.claim(2)
        val before = pins.stored

        val undo = checkNotNull(actions.swap(2, SwapOption.New))

        assertEquals(2, tracked.size)
        assertEquals(tracked.toSet(), pins.stored.takeLast(2).map { it.vehicle }.toSet())
        assertEquals(listOf(7L, 8L, 1L, 2L), pins.stored.filter { it.removal == null }.map { it.id })

        assertTrue(actions.undo(undo))
        assertEquals(before, pins.stored)
        assertEquals(1, tracked.size)
        assertEquals(2, edits)
    }

    @Test
    fun undoLeavesPinsAloneThatATripHasChangedSince() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        pins.apply(PinChanges(mapOf(2L to 300L), emptySet(), emptyList()))

        assertFalse(actions.undo(undo))

        assertEquals(PinRemoval(300, PinRemoval.By.TRIP), pins.stored.last().removal)
        assertEquals(1, tracked.size)
    }

    @Test
    fun undoIsTooLateOnceTheTripHasLeftAPin() = runTest {
        val volvo = Vehicle(vehicles.add(Vehicle(0, Transport.VEHICLE, 0, "Volvo")), Transport.VEHICLE, 0, "Volvo")
        val mazda = Vehicle(vehicles.add(Vehicle(0, Transport.VEHICLE, 1, "Mazda")), Transport.VEHICLE, 1, "Mazda")
        val underWay = car.copy(vehicle = volvo)
        pins.addPin(underWay)
        pins.addPin(driven.copy(timeMillis = 120, vehicle = mazda))
        val undo = checkNotNull(actions.swap(2, SwapOption.Other(underWay)))
        val fiat = pins.stored.last().vehicle?.id
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.BICYCLE, 400, Place(52.9, 5.0)))))
        assertTrue("one of another transport doesn't matter", actions.undo(undo))

        val again = checkNotNull(actions.swap(2, SwapOption.Other(underWay)))
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.VEHICLE, 500, Place(52.9, 5.0), fiat))))
        val stored = pins.stored
        assertFalse(actions.undo(again))
        assertEquals(stored, pins.stored)
        assertEquals(2, tracked.size)
    }

    @Test
    fun undoGoesThroughAfterANoteAndKeepsIt() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        pins.linkVehicles(500.0)
        val before = pins.stored.takeLast(2)
        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        pins.setNote(2, "level 2")

        assertTrue(actions.undo(undo))
        assertEquals(listOf(before[0], before[1].copy(note = "level 2")), pins.stored.takeLast(2))
    }

    @Test
    fun undoKeepsAVehicleThatGotANameMeanwhile() = runTest {
        pins.addPin(driven)
        pins.linkVehicles(500.0)
        pins.claim(2)
        val before = pins.stored.last().vehicle
        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        actions.edit(2) { it.copy(name = "Fiat") }

        assertTrue(actions.undo(undo))

        assertEquals(listOf("Fiat"), vehicles.stored.mapNotNull { it.name })
        assertEquals(before, pins.stored.last().vehicle)
    }

    @Test
    fun aSwapKeepsTheEarlierParkingsWithWhatTheAppHadThoughtItWasAndUndoForgetsWhatItLearned() = runTest {
        driveOn()
        pins.linkVehicles(500.0)
        pins.claim(3)
        val before = pins.stored
        val unsaid = vehicles.stored

        val undo = checkNotNull(actions.swap(3, SwapOption.New))
        actions.edit(1) { it.copy(name = "Volvo") }
        assertEquals(listOf("Volvo", "Volvo", null), carNames())
        actions.edit(1) { it.copy(name = null) }

        assertTrue(actions.undo(undo))
        assertEquals(before.map { it.id to it.vehicle?.id }, pins.stored.map { it.id to it.vehicle?.id })
        assertEquals(unsaid, vehicles.stored)
    }

    @Test
    fun aNamelessVehicleThatASwapLeavesWithoutAPlaceIsNotTrackedUntilThatIsUndone() = runTest {
        pins.addPin(driven)
        pins.linkVehicles(500.0)
        pins.claim(2)
        val nameless = tracked.single()

        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        assertFalse(nameless.id in tracked.map { it.id })

        assertTrue(actions.undo(undo))
        assertEquals(listOf(nameless), tracked)
        assertEquals(nameless, pins.stored.last().vehicle)
    }

    @Test
    fun whatIsNoLongerAnOptionChangesNothing() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        assertEquals("a guess", listOf(SwapOption.New), actions.swapOptions(2).first())

        assertNull(actions.swap(2, SwapOption.Other(car)))
        assertNull(actions.swap(1, SwapOption.New))

        assertEquals(listOf(car, driven), pins.stored.takeLast(2).map { it.copy(vehicle = null) })
        assertTrue(tracked.isEmpty())
        assertEquals(0, edits)
    }

    @Test
    fun aRemovedVehicleLeavesAndKeepsItsNameOnItsParkingsOnly() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        clock.advance(Duration.ofMinutes(1))

        assertNotNull(actions.remove(vehicles.stored.single { it.name == "Gazelle" }.id))

        val gone = pins.stored.first { it.id == 7L }
        assertEquals(PinRemoval(clock.millis(), PinRemoval.By.CORRECTION), gone.removal)
        assertEquals("Gazelle" to true, gone.vehicle?.let { it.name to it.isFormer })
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.BICYCLE, clock.millis() + 900_000, Place(53.0, 5.0)))))
        pins.linkVehicles(500.0)
        assertEquals("the next ride is with another", null, pins.stored.last().vehicle?.name)
    }

    @Test
    fun aVehicleThatIsNotThereIsNotRemoved() = runTest {
        assertNull(actions.remove(99))
    }

    @Test
    fun aRemovalIsTakenBackWithEverythingAsItWas() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle", picture = Picture(byteArrayOf(1))) }
        val before = pins.stored to vehicles.stored

        val undo = checkNotNull(actions.remove(vehicles.stored.single { it.isTracked }.id))

        assertTrue(actions.undo(undo))
        assertEquals(before, pins.stored to vehicles.stored)
    }

    @Test
    fun theRemovalOfAVehicleThatStandsNowhereIsTakenBackToo() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        pins.remove(7)
        val id = vehicles.stored.single { it.isTracked }.id

        val undo = checkNotNull(actions.remove(id))
        assertTrue(vehicles.stored.none { it.isTracked })

        assertTrue(actions.undo(undo))
        assertEquals(listOf(id), vehicles.stored.filter { it.isTracked }.map { it.id })
    }

    @Test
    fun aRemovalIsNotTakenBackOnceARideHasEndedSince() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        val undo = checkNotNull(actions.remove(vehicles.stored.single { it.isTracked }.id))
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.BICYCLE, 900_000, Place(53.0, 5.0)))))

        assertFalse(actions.undo(undo))
        assertTrue(vehicles.stored.none { it.isTracked })
    }

    @Test
    fun aFormerVehicleStaysAsItWas() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        actions.remove(vehicles.stored.single { it.isTracked }.id)

        actions.edit(7) { it.copy(name = null) }
        actions.edit(7) { it.copy(name = "Old Gazelle") }

        assertEquals("Gazelle" to false, pins.stored.first { it.id == 7L }.vehicle?.let { it.name to it.isTracked })
    }

    @Test
    fun aTripThatTurnsOutToBeNoneDoesNotBringARemovedVehicleBack() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        pins.apply(PinChanges(mapOf(7L to 250L), emptySet(), emptyList()))

        actions.remove(vehicles.stored.single { it.isTracked }.id)

        assertEquals(PinRemoval(250, PinRemoval.By.CORRECTION), pins.stored.first { it.id == 7L }.removal)
    }

    /** A trip took the car, which then was removed, and ended where the van stands now, or so it was said; but it was yet another. */
    @Test
    fun aSwapDoesNotPutARemovedVehicleBack() = runTest {
        pins.addPin(car)
        actions.edit(1) { it.copy(name = "Red car") }
        pins.apply(PinChanges(mapOf(1L to 150L), emptySet(), emptyList()))
        actions.remove(vehicles.stored.single { it.name == "Red car" }.id)
        pins.addPin(driven)
        actions.edit(2) { it.copy(name = "Van") }

        actions.swap(2, SwapOption.New)

        val gone = pins.stored.first { it.id == 1L }
        assertEquals("Red car" to true, gone.vehicle?.name to (gone.removal != null))
    }
}
