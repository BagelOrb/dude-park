package com.bagelorb.dudepark.feature.tracking

import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeLocationSource
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.aLoc
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(TestKind.Logic::class)
class StillSkippingSourceTest {
    private val gps = FakeLocationSource()
    private val estimates = FakeActivityEstimateRepository()
    private val start = Instant.parse("2026-01-01T10:00:00Z")
    private val clock = TestClock(start)
    private val received = mutableListOf<Loc>()

    private val isPolling get() = gps.activeLocCollectors == 1

    private val source = StillSkippingSource(gps, estimates, testSettingsRepository(), clock)

    private fun recording(block: suspend TestScope.() -> Unit) = runTest {
        val job = launch { source.locs(60_000).collect { received += it } }
        runCurrent()
        block()
        job.cancel()
    }

    private suspend fun TestScope.estimate(minute: Int, type: ActivityType = ActivityType.STILL, confidence: Int = 100) {
        estimates.save(ActivityEstimate(start + Duration.ofMinutes(minute.toLong()), mapOf(type to confidence)))
        runCurrent()
    }

    private suspend fun TestScope.loc(minute: Int, latitude: Double = 52.0, accuracyMeters: Float = 5f) {
        gps.emitLoc(aLoc(latitude, accuracyMeters = accuracyMeters, time = start + Duration.ofMinutes(minute.toLong())))
        runCurrent()
    }

    /** Still for four minutes, a loc and an estimate each: enough for the GPS to rest. */
    private suspend fun TestScope.settle() = (0..3).forEach {
        estimate(it)
        if (isPolling) loc(it)
    }

    private fun minutesReceived() = received.map { Duration.between(start, it.time).toMinutes().toInt() }

    @Test
    fun gpsRestsOnceEveryEstimateHasBeenSureOfStillForAWhile() = recording {
        estimate(0)
        loc(0)
        estimate(2)
        assertTrue(isPolling)
        estimate(3)

        assertEquals(0, gps.activeLocCollectors)
    }

    @Test
    fun gpsGoesOnWithTheFirstEstimateThatIsNotSureOfStill() {
        for ((type, confidence) in listOf(ActivityType.IN_VEHICLE to 90, ActivityType.UNKNOWN to 40, ActivityType.TILTING to 100, ActivityType.STILL to 60)) {
            val test = StillSkippingSourceTest()
            test.recording {
                with(test) {
                    settle()
                    assertEquals(false, isPolling)
                    estimate(4, type, confidence)
                    assertTrue("$type", isPolling)
                    estimate(5)
                    assertTrue("$type: the standstill begins anew", isPolling)
                }
            }
        }
    }

    @Test
    fun gpsGoesOnWithoutEstimatesOrWithoutAPlace() = recording {
        (0..10).forEach { loc(it) }
        assertTrue(isPolling)
        (11..20).forEach { estimate(it) }

        assertTrue(isPolling)
    }

    @Test
    fun anEstimateFromBeforeTheRecordingDoesNotCount() = runTest {
        estimate(0)
        val job = launch { StillSkippingSource(gps, estimates, testSettingsRepository(), clock).locs(60_000).collect { received += it } }
        runCurrent()
        loc(9)
        estimate(10)

        assertTrue(isPolling)
        job.cancel()
    }

    @Test
    fun itMayBeSilentWhileGpsRestsAndNotAfterThat() = recording {
        assertEquals(false, source.mayBeSilent.value)
        settle()
        assertEquals(true, source.mayBeSilent.value)
        estimate(4, ActivityType.IN_VEHICLE)

        assertEquals(false, source.mayBeSilent.value)
    }

    // GPS can't rest without a place, so it goes on searching, but somebody who sits in a basement misses nothing.
    @Test
    fun itMayBeSilentWhereNoLocComesInDuringAStandstill() = recording {
        loc(0)
        estimate(1)
        assertTrue(isPolling)

        assertEquals(true, source.mayBeSilent.value)
    }

    // Then it isn't the place: Android may give this recording no locs at all, and the user has to know before leaving.
    @Test
    fun itMayNotBeSilentBeforeTheFirstLocAlsoDuringAStandstill() = recording {
        (0..10).forEach { estimate(it) }

        assertEquals(false, source.mayBeSilent.value)
    }

    @Test
    fun theNextRecordingMayNotBeSilentBecauseTheLastOneEndedStill() = runTest {
        val job = launch { source.locs(60_000).collect {} }
        runCurrent()
        settle()
        job.cancel()
        runCurrent()

        assertEquals(false, source.mayBeSilent.value)
    }

    @Test
    fun theMostAccurateLocOfTheStandstillIsRepeatedWhileGpsRests() = recording {
        loc(0, latitude = 51.0, accuracyMeters = 1f) // still moving
        estimate(1)
        loc(1, latitude = 52.0001, accuracyMeters = 30f)
        loc(2, latitude = 52.0002, accuracyMeters = 4f)
        loc(3, latitude = 52.0003, accuracyMeters = 20f)
        estimate(4)
        estimate(5)
        estimate(6)

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), minutesReceived().sorted())
        val repeated = received.filter { it.provider == "still" }
        assertEquals(listOf(52.0002, 52.0002, 52.0002), repeated.map { it.latitude })
    }

    @Test
    fun aSilenceOfTheEstimatesIsFilledUpToOneIntervalBeforeTheMovement() = recording {
        settle()
        estimate(20, ActivityType.IN_VEHICLE)

        assertEquals((0..19).toList(), minutesReceived())
    }

    @Test
    fun theLogGoesOnWhileGoogleIsSilentSoStoppingLosesNothing() = recording {
        settle()
        repeat(17) {
            clock.advance(Duration.ofMinutes(1))
            advanceTimeBy(60_000)
            runCurrent()
        }
        clock.advance(Duration.ofMinutes(3)) // asleep: the timer stood still
        advanceTimeBy(60_000)
        runCurrent()

        assertEquals((0..19).toList(), minutesReceived())
        assertEquals(false, isPolling)
    }

    @Test
    fun gpsGoesOnWhileTheLocsMoveWhateverTheEstimatesSay() = recording {
        (0..10).forEach {
            estimate(it)
            loc(it, latitude = 52.0 + it * 0.01)
        }

        assertTrue(isPolling)
        assertEquals((0..10).toList(), minutesReceived())
    }

    /** The whole chain: what trips leave is the same as with a GPS that never rests, even though it comes back late. */
    @Test
    fun parkPinsAreTheSameWhileGpsRests() = runTest {
        for ((minutes, isSilent) in listOf(20 to false, 90 to false, 600 to false, 600 to true)) {
            val day = SimulatedLog().stay(20).drive(10).stay(minutes).drive(20).stay(60)
            val arrival = day.locs[29].time
            val estimates = FakeActivityEstimateRepository()
            val locs = FakeLocRepository()
            val gps = FakeLocationSource()
            val pins = FakeParkPinRepository()
            val clock = TestClock(day.now)
            val source = StillSkippingSource(gps, estimates, testSettingsRepository(), clock)
            val job = launch { source.locs(60_000).collect { locs.save(it) } }
            runCurrent()
            var polls = 0
            day.locs.zip(day.estimates).forEach { (loc, estimate) ->
                if (gps.activeLocCollectors == 1) polls++
                gps.emitLoc(loc)
                runCurrent()
                val sinceArrival = Duration.between(arrival, loc.time).toMinutes()
                if (!isSilent || sinceArrival !in 6..minutes) estimates.save(estimate)
                runCurrent()
            }
            job.cancel()
            testParkPinKeeper(locs, estimates, pins, testSettingsRepository(), clock).onTrackingStopped()

            assertTrue("$minutes, silent $isSilent: $polls polls", polls < 50)
            val pin = pins.parked.single()
            val end = SimulatedLog.longitudeOf(18_000.0)
            assertTrue("$minutes, silent $isSilent", metersBetween(Place(pin.latitude, pin.longitude), Place(52.0, end)) < 100)
        }
    }
}
