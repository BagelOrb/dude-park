package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.history.HistoryFilter
import com.bagelorb.dudepark.domain.history.OfVehicle
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Three days: a drive on the first, a ride on the second and a drive on the third, with a walk after it. */
@Category(TestKind.Logic::class)
class TripHistoryTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val pins = FakeParkPinRepository()
    private val log = SimulatedLog(Instant.parse("2026-01-01T10:00:00Z")).apply {
        stay(20).drive(10).stay(1440).cycle(20).stay(1440).drive(12).walk(10).stay(30)
    }
    private val any = HistoryFilter(OfVehicle.Any)

    private suspend fun history(log: SimulatedLog = this.log): TripHistory {
        log.locs.forEach { locs.save(it) }
        log.estimates.forEach { estimates.save(it) }
        val own = OwnData(locs, estimates, FakeParkingMarkRepository(), testSettingsRepository(), FakeClassCorrectionRepository())
        return TripHistory(own, pins, TestClock(log.now), Dispatchers.Unconfined)
    }

    private suspend fun TripHistory.found(filter: HistoryFilter, wanted: Int = 10) = read(filter, wanted).first { it.isDone }

    @Test
    fun allTripsAreThereNewestFirstWithTheirWay() = runTest {
        val page = history().found(any)

        assertTrue(page.isAll)
        assertEquals(listOf(ActivityClass.VEHICLE, ActivityClass.BICYCLE, ActivityClass.VEHICLE), page.entries.map { it.item.activityClass })
        assertEquals(listOf(7200.0, 5000.0, 6000.0), page.entries.map { it.item.meters }.zip(listOf(7200.0, 5000.0, 6000.0)) { is_, about -> if (Math.abs(is_ - about) < 800) about else is_ })
    }

    @Test
    fun noMoreOfTheLogIsReadThanIsAskedFor() = runTest {
        val page = history().found(any, wanted = 1)

        assertEquals(1, page.entries.size)
        assertFalse(page.isAll)
    }

    @Test
    fun walkingAndStandingStillAreThereWhenAskedForAndWholeOverMidnight() = runTest {
        val history = history()

        val walks = history.found(any.copy(also = setOf(ActivityClass.ON_FOOT))).entries
        val stays = history.found(any.copy(also = setOf(ActivityClass.STILL))).entries.filter { it.item.activityClass == ActivityClass.STILL }

        assertEquals(ActivityClass.ON_FOOT, walks.first().item.activityClass)
        assertEquals(4, walks.size)
        assertEquals(listOf(30, 1440, 1440, 20), stays.map { Duration.ofMillis(it.item.endMillis - it.item.startMillis).toMinutes() }.zip(listOf(30, 1440, 1440, 20)) { is_, about -> if (Math.abs(is_ - about) <= 5) about else is_.toInt() })
    }

    @Test
    fun aVehicleHasTheTripsOfItsPinsAndTheRestIsOfNone() = runTest {
        val history = history()
        val newest = history.found(any).entries.first().item
        val end = newest.way.last()
        val car = Vehicle(7, Transport.VEHICLE, 0, "Red car")
        val before = history.found(HistoryFilter(OfVehicle.One(7)))
        pins.addPin(ParkPin(1, newest.endMillis, end.latitude, end.longitude, Transport.VEHICLE, 0, vehicle = car))

        assertEquals(0, before.entries.size)
        assertEquals(listOf(newest to car), history.found(HistoryFilter(OfVehicle.One(7))).entries.map { it.item to it.vehicle })
        assertEquals(2, history.found(HistoryFilter(OfVehicle.None)).entries.size)
        assertEquals("what is being changed stays", 3, history.found(HistoryFilter(OfVehicle.None, kept = newest.key)).entries.size)
    }

    @Test
    fun aTripOverTheEndOfADayIsThereOnceAndWhole() = runTest {
        // The history is cut a whole number of days before now, which is halfway the drive.
        val log = SimulatedLog().apply { stay(60).drive(120).stay(1380) }

        val trip = history(log).found(any).entries.single().item

        assertEquals(120.0, (trip.endMillis - trip.startMillis) / 60_000.0, 3.0)
    }

    @Test
    fun withoutALogThereIsNothing() = runTest {
        assertEquals(HistoryPage(emptyList(), isDone = true, isAll = true), history(SimulatedLog()).found(any))
    }
}
