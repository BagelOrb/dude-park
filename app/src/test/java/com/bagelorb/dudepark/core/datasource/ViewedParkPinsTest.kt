package com.bagelorb.dudepark.core.datasource

import app.cash.turbine.test
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(TestKind.Logic::class)
class ViewedParkPinsTest {
    private val settings = testSettingsRepository().settings.value
    private val current = MutableStateFlow(Current(null, settings))
    private val pin = ParkPin(1, 1000, 52.0, 4.0, Transport.BICYCLE, 0)
    private val own = FakeParkPinRepository().apply { addPin(pin) }
    private val viewed = ViewedParkPins(own, current)

    @Test
    fun anOpenedExportHasNoPinsAndMineComeBackAfterIt() = runTest {
        viewed.observeParked().test {
            assertEquals(listOf(pin), awaitItem())
            current.value = Current("an export", settings)
            assertEquals(emptyList<ParkPin>(), awaitItem())
            current.value = Current(null, settings)
            assertEquals(listOf(pin), awaitItem())
        }
    }

    @Test
    fun myPinsCannotBeChangedWhileAnExportIsOpen() = runTest {
        current.value = Current("an export", settings)
        assertFalse(viewed.remove(1))
        assertEquals(listOf(pin), own.parked)
        own.remove(1)
        assertFalse(viewed.putBack(1))
        assertEquals(emptyList<ParkPin>(), own.parked)
        own.putBack(1)

        current.value = Current(null, settings)
        assertTrue(viewed.remove(1))
        assertTrue(viewed.putBack(1))
        assertEquals(listOf(pin), own.parked)
    }
}
