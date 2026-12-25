package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.domain.pins.NewPin
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.SwapOption
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleActionsTest {
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles).apply {
        addPin(ParkPin(7, 100, 52.0, 5.0, Transport.BICYCLE, 0))
        addPin(ParkPin(8, 200, 52.0, 5.0, Transport.BICYCLE, 0))
    }
    private val clock = TestClock()
    private var edits = 0
    private val actions = VehicleActions(vehicles, pins, { 500.0 }, clock) { edits++ }

    @Test
    fun theFirstWordAboutAPinMakesItsVehicleAndLaterOnesChangeIt() = runTest {
        actions.edit(7) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(color = "red") }

        val bike = Vehicle(1, Transport.BICYCLE, clock.millis(), name = "Gazelle", color = "red")
        assertEquals(listOf(bike), vehicles.stored)
        assertEquals(listOf(bike, null), pins.stored.map { it.vehicle })
        assertEquals(2, edits)
    }

    @Test
    fun twoFirstWordsAtOnceMakeOneVehicle() = runTest {
        launch { actions.edit(7) { it.copy(name = "Gazelle") } }
        launch { actions.edit(7) { it.copy(color = "red") } }
        testScheduler.advanceUntilIdle()

        assertEquals(1, vehicles.stored.size)
    }

    @Test
    fun nothingNewOrNoPinChangesNothing() = runTest {
        actions.edit(9) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(name = "Gazelle") }
        actions.edit(7) { it.copy(name = "Gazelle") }

        assertEquals(1, vehicles.stored.size)
        assertEquals(1, edits)
    }

    private val car = ParkPin(1, 100, 52.0, 5.0, Transport.VEHICLE, 0, PinRemoval(150, PinRemoval.By.TRIP))
    private val driven = ParkPin(2, 200, 52.5, 5.0, Transport.VEHICLE, 0)

    @Test
    fun aSwapStoresTheVehiclesItMadeAndUndoTakesAllBack() = runTest {
        pins.addPin(car)
        pins.addPin(driven)

        val undo = checkNotNull(actions.swap(2, SwapOption.New))

        assertEquals(listOf(1L, 2L), vehicles.stored.map { it.id }.sorted())
        assertEquals(setOf(1L, 2L), pins.stored.takeLast(2).mapNotNull { it.vehicle?.id }.toSet())
        assertEquals(listOf(7L, 8L, 1L, 2L), pins.stored.filter { it.removal == null }.map { it.id })

        assertTrue(actions.undo(undo))
        assertEquals(listOf(car, driven), pins.stored.takeLast(2))
        assertTrue(vehicles.stored.isEmpty())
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
        assertEquals(2, vehicles.stored.size)
    }

    @Test
    fun undoIsTooLateOnceTheTripHasLeftAPin() = runTest {
        pins.addPin(car)
        pins.addPin(driven.copy(timeMillis = 120))
        val undo = checkNotNull(actions.swap(2, SwapOption.Other(car)))
        val fiat = pins.stored.last().vehicle?.id
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.BICYCLE, 400, Place(52.9, 5.0)))))
        assertTrue("one of another transport doesn't matter", actions.undo(undo))

        val again = checkNotNull(actions.swap(2, SwapOption.Other(car)))
        pins.apply(PinChanges(emptyMap(), emptySet(), listOf(NewPin(Transport.VEHICLE, 500, Place(52.9, 5.0), fiat))))
        val stored = pins.stored
        assertFalse(actions.undo(again))
        assertEquals(stored, pins.stored)
        assertEquals(2, vehicles.stored.size)
    }

    @Test
    fun undoGoesThroughAfterANoteAndKeepsIt() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        pins.setNote(2, "level 2")

        assertTrue(actions.undo(undo))
        assertEquals(listOf(car, driven.copy(note = "level 2")), pins.stored.takeLast(2))
    }

    @Test
    fun undoKeepsAVehicleThatGotANameMeanwhile() = runTest {
        pins.addPin(driven)
        val undo = checkNotNull(actions.swap(2, SwapOption.New))
        actions.edit(2) { it.copy(name = "Fiat") }

        assertTrue(actions.undo(undo))

        assertEquals(listOf("Fiat"), vehicles.stored.map { it.name })
        assertEquals(null, pins.stored.last().vehicle)
    }

    @Test
    fun whatIsNoLongerAnOptionChangesNothing() = runTest {
        pins.addPin(car)
        pins.addPin(driven)
        assertEquals(listOf(SwapOption.New), actions.swapOptions(2).first())

        assertNull(actions.swap(2, SwapOption.Other(car)))
        assertNull(actions.swap(1, SwapOption.New))

        assertEquals(listOf(car, driven), pins.stored.takeLast(2))
        assertEquals(0, edits)
    }
}
