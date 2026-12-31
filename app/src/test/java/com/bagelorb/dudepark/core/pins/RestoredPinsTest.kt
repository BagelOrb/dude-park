package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * The car was driven from home to the shop. Then a small backup copy, with the pins as they were [WAIT] after the drive, was restored with
 * a full one whose log ends before it. Tracking goes on at the shop.
 */
@Category(TestKind.Logic::class)
class RestoredPinsTest {
    private val locs = FakeLocRepository()
    private val pins = FakeParkPinRepository()

    private fun known(until: Instant) = object : RestoredPins {
        override val knownUntil = until

        override suspend fun follow(since: Instant, look: suspend () -> Boolean) {
            look()
        }
    }

    private suspend fun trackOnAfterTheRestore() {
        val whole = SimulatedLog().stay(120).drive(10)
        SimulatedLog().stay(60).locs.forEach { locs.save(it) }
        val taken = PinRemoval(whole.now.minusSeconds(600).toEpochMilli(), PinRemoval.By.TRIP)
        pins.addPin(ParkPin(HOME, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), Transport.VEHICLE, 0, taken))
        pins.addPin(ParkPin(SHOP, whole.now.toEpochMilli(), SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0))
        val madeAt = whole.now + WAIT
        val clock = TestClock(madeAt)
        val keeper = testParkPinKeeper(locs, FakeActivityEstimateRepository(), pins, clock = clock, restored = known(madeAt))
        keeper.startOver()
        repeat(60) {
            clock.advance(Duration.ofMinutes(1))
            locs.save(aLoc(latitude = SimulatedLog.latitudeOf(0.0), longitude = SimulatedLog.longitudeOf(6000.0), time = clock.instant()))
            keeper.lookSoon()
        }
    }

    @Test
    fun theCarStaysWhereTheSmallCopySaysAlthoughTheLogMissesTheDrive() = runTest {
        trackOnAfterTheRestore()

        assertEquals(listOf(SHOP), pins.parked.map { it.id })
        assertEquals("and no other pin was made", 2, pins.stored.size)
    }

    private companion object {
        const val HOME = 1L
        const val SHOP = 2L
        val WAIT: Duration = Duration.ofMinutes(5)
    }
}
