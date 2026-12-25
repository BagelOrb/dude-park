package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.TestClock
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleActionsTest {
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles).apply {
        addPin(ParkPin(7, 100, 52.0, 5.0, Transport.BICYCLE, 0))
        addPin(ParkPin(8, 200, 52.0, 5.0, Transport.BICYCLE, 0))
    }
    private val clock = TestClock()
    private var edits = 0
    private val actions = VehicleActions(vehicles, pins, clock) { edits++ }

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
}
