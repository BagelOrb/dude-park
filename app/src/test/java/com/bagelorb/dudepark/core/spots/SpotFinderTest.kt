package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import com.bagelorb.dudepark.domain.spots.StoryStep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Over a day in which a drive ends 6 km east, a second one 12 km east and a walk follows. */
@Category(TestKind.Logic::class)
class SpotFinderTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val marks = FakeParkingMarkRepository()
    private val pins = FakeParkPinRepository()
    private val log = SimulatedLog().apply { stay(20).drive(10).stay(20).drive(10).walk(5).stay(30) }

    private fun finder(settings: Map<String, Any?> = emptyMap()) = SpotFinder(
        OwnData(locs, estimates, marks, testSettingsRepository(overrides = settings), FakeClassCorrectionRepository()), pins, FakeVehicleRepository(), TestClock(log.now), Dispatchers.Unconfined,
    )

    private suspend fun record() {
        log.locs.forEach { locs.save(it) }
        log.estimates.forEach { estimates.save(it) }
    }

    private fun place(east: Double) = Place(SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east))

    private fun pin(id: Long, east: Double) = place(east).let { ParkPin(id, log.now.toEpochMilli(), it.latitude, it.longitude, Transport.VEHICLE, 0) }

    private fun assertNear(east: Double, spot: ParkingSpot) = assertTrue("$spot", metersBetween(place(east), spot.place) < 100)

    @Test
    fun theOtherSpotsAreWhereTheDrivesEndedNewestFirst() = runTest {
        record()

        val others = finder().others(shown = emptyList()).first()

        assertEquals(2, others.size)
        assertNear(12_000.0, others[0])
        assertNear(6_000.0, others[1])
    }

    @Test
    fun theShownSpotIsNotAmongTheOthers() = runTest {
        record()
        pins.addPin(pin(1, 12_000.0))
        val finder = finder()

        val others = finder.others(finder.current.first().guesses).first()

        assertNear(6_000.0, others.single())
    }

    @Test
    fun theOthersGoBackAsFarAsTheSettingSays() = runTest {
        record()

        val others = finder(mapOf("pins.candidateHours" to 1)).others(emptyList()).first()

        assertNear(12_000.0, others.single())
    }

    @Test
    fun theStoryTellsOfTheDriveAndTheWalk() = runTest {
        record()
        val finder = finder()
        val parked = finder.others(emptyList()).first().first()

        val steps = finder.story(parked)
        val at = steps.indexOf(StoryStep.Parked(parked.timeMillis))

        assertEquals(ActivityClass.VEHICLE, (steps[at - 1] as StoryStep.Activity).activityClass)
        assertEquals(ActivityClass.ON_FOOT, (steps[at + 1] as StoryStep.Activity).activityClass)
    }

    @Test
    fun theLastTripToASpotTellsWhenItWasAndItsWay() = runTest {
        record()
        val finder = finder()
        val (second, first) = finder.others(emptyList()).first()

        val trip = checkNotNull(finder.lastTrip(second))

        assertEquals(10.0, (trip.endMillis - trip.startMillis) / 60_000.0, 1.0)
        assertEquals(6_000.0, trip.meters, 700.0)
        assertTrue(metersBetween(place(6_000.0), trip.way.first()) < 700)
        assertTrue(metersBetween(place(12_000.0), trip.way.last()) < 100)
        assertEquals(first.timeMillis, finder.lastTrip(first)?.endMillis)
    }

    @Test
    fun aSpotWithoutARecordedTripHasNoLastTrip() = runTest {
        record()
        val spot = finder().others(emptyList()).first().first()

        assertNull(finder().lastTrip(spot.copy(transport = Transport.BICYCLE)))
        assertNull(finder().lastTrip(spot.copy(timeMillis = spot.timeMillis - 86_400_000)))
        assertNull(finder().lastTrip(spot.copy(transport = null)))
    }

    @Test
    fun aSpotIsFoundByItsSourceUntilItIsGone() = runTest {
        marks.addMark(ParkingMark(4, 1_000, 52.0, 5.0, null, 1_000))
        val finder = finder()

        assertEquals(1_000L, finder.spot(SpotSource.Mark(4)).first()?.timeMillis)
        marks.delete(4)
        assertNull(finder.spot(SpotSource.Mark(4)).first())
        val ride = SpotSource.RideEnd(Transport.BICYCLE, 5, place(1.0))
        assertEquals(ride, finder.spot(ride).first()?.source)
    }
}
