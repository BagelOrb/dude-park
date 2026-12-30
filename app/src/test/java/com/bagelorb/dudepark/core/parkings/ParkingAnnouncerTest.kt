package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.OwnData
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.FakeVehicleRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.NewPin
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.Place
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

/** What the notification says during simulated days, recorded loc by loc as tracking does. */
@Category(TestKind.Logic::class)
class ParkingAnnouncerTest {
    /** Keeps what it was told, as the notification shade does also when the process dies. */
    private class Shade : ParkingNotification {
        data class Shown(val parking: Parking, val quiet: Boolean, val latest: Loc?)

        val all = mutableListOf<Shown>()
        var now: Shown? = null
        val loud get() = all.count { !it.quiet }

        override val pinId get() = (now?.parking?.source as? ParkingSource.Pin)?.id

        override fun show(parking: Parking, latest: Loc?, quiet: Boolean) {
            now = Shown(parking, quiet, latest).also { all += it }
        }

        override fun hide() {
            now = null
        }
    }

    private val shade = Shade()
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val vehicles = FakeVehicleRepository()
    private val pins = FakeParkPinRepository(vehicles)
    private val settings = testSettingsRepository()
    private val log = SimulatedLog()
    private val clock = TestClock(log.now)
    private val own = OwnData(locs, estimates, FakeParkingMarkRepository(clock::millis), settings, FakeClassCorrectionRepository())
    private var process = Job()
    private var announcer = announcer()
    private var keeper = keeper()

    private fun announcer() = ParkingAnnouncer(
        ParkingFinder(own, pins, vehicles, clock, Dispatchers.Unconfined), pins, locs.observeLatest(), settings, clock, shade,
        CoroutineScope(process + Dispatchers.Unconfined),
    )

    private fun keeper() = testParkPinKeeper(locs, estimates, pins, settings, clock, onNewPins = { announcer.announce(it) })

    private fun restart() {
        process.cancel()
        process = Job()
        announcer = announcer()
        keeper = keeper()
        keeper.lookSoon()
    }

    /** Records what [block] adds to the log, with a look after each loc if the app [looks]. */
    private suspend fun record(looks: Boolean = true, block: SimulatedLog.() -> Unit) {
        val (locsBefore, estimatesBefore) = log.locs.size to log.estimates.size
        log.block()
        val news = log.estimates.drop(estimatesBefore).associateBy { it.time }
        log.locs.drop(locsBefore).forEach { loc ->
            clock.advance(Duration.between(clock.instant(), loc.time))
            news[loc.time]?.let { estimates.save(it) }
            locs.save(loc)
            if (looks) keeper.lookSoon()
        }
    }

    /** A tracked vehicle where the log begins, for days already. */
    private fun track(name: String, transport: Transport = Transport.VEHICLE): Vehicle {
        val id = vehicles.add(Vehicle(0, transport, createdMillis = vehicles.stored.size.toLong(), name = name))
        val vehicle = vehicles.stored.first { it.id == id }
        val since = clock.millis() - Duration.ofDays(3).toMillis()
        val (lat, lon) = SimulatedLog.latitudeOf(0.0) to SimulatedLog.longitudeOf(0.0)
        pins.addPin(ParkPin(pins.stored.size + 1L, since, lat, lon, transport, since, vehicle = vehicle))
        return vehicle
    }

    private val said get() = shade.now?.parking?.vehicle?.name

    @Test
    fun endingATripGivesOneNotificationOfTheVehicle() = runTest {
        track("Red car")

        record { stay(20).drive(10).walk(5).stay(60) }

        assertEquals("Red car", said)
        assertEquals(pins.parked.single().id, shade.pinId)
        assertEquals(1, shade.all.size)
        assertEquals(1, shade.loud)
    }

    @Test
    fun itComesOnceTheTripHasEndedAndNotAtATrafficLight() = runTest {
        track("Red car")

        record { stay(20).drive(10).stay(3).drive(5).stay(3) }
        assertNull(shade.now)

        record { stay(4) }
        assertNotNull(shade.now)
    }

    @Test
    fun whoIsStillAtTheVehicleAsInAJamHearsNothing() = runTest {
        track("Red car")

        record { stay(20).drive(10).stay(20) }
        assertEquals(listOf(true), shade.all.map { it.quiet })

        record { walk(5).stay(20) }
        assertEquals("not later either", 1, shade.all.size)
    }

    @Test
    fun stoppingTheTrackingAtTheCarSaysSoAtOnce() = runTest {
        track("Red car")
        record { stay(20).drive(10) }

        keeper.onTrackingStopped()

        assertEquals("Red car", said)
    }

    @Test
    fun drivingOffTakesItAwayAndTheNextParkingIsAnnouncedAnew() = runTest {
        track("Red car")
        record { stay(20).drive(10).walk(3).stay(60).walk(3, northPerMinute = -80.0) }

        record { drive(6) }
        assertNull(shade.now)

        record { drive(6).walk(3).stay(20) }
        assertEquals(2, shade.loud)
    }

    @Test
    fun theLastOfTwoVehiclesIsTheOneItIsAbout() = runTest {
        track("Red car")
        track("Bicycle of Kim", Transport.BICYCLE)
        record { stay(20).drive(10).stay(30).drive(10, eastPerMinute = -600.0).stay(30).cycle(10).stay(30) }

        assertEquals("Bicycle of Kim", said)
        assertEquals("the car is still parked", 2, pins.parked.size)
    }

    @Test
    fun aDriveThatTurnsOutToBeARideIsCorrectedWithoutASound() = runTest {
        record { stay(20).drive(10).stay(20) }
        val car = pins.parked.single()
        assertEquals(Transport.VEHICLE, shade.now?.parking?.transport)

        val ids = pins.apply(
            PinChanges(
                mapOf(car.id to car.timeMillis), emptySet(),
                listOf(NewPin(Transport.BICYCLE, car.timeMillis + 60_000, Place(car.latitude, car.longitude))),
            ),
        )
        announcer.announce(ids.toSet())

        assertEquals(Transport.BICYCLE, shade.now?.parking?.transport)
        assertEquals(true, shade.now?.quiet)
    }

    @Test
    fun aCorrectionOfATrackedVehicleMakesNoSecondSound() = runTest {
        val bicycle = track("Bicycle of Kim", Transport.BICYCLE)
        track("Red car")
        record { stay(20).drive(10).walk(3).stay(20) }
        val car = pins.parked.first { it.transport == Transport.VEHICLE }

        val place = Place(car.latitude, car.longitude)
        val new = NewPin(Transport.BICYCLE, car.timeMillis, place, vehicleId = bicycle.id)
        announcer.announce(
            pins.apply(PinChanges(mapOf(car.id to car.timeMillis), emptySet(), listOf(new))).toSet(),
        )

        assertEquals("Bicycle of Kim", said)
        assertEquals(1, shade.loud)
    }

    @Test
    fun itFollowsWhatTheUserChangesWithoutASound() = runTest {
        val car = track("Red car")
        record { stay(20).drive(10).walk(3).stay(20) }

        pins.move(checkNotNull(shade.pinId), LatLon(52.1, 5.1))
        vehicles.update(car.copy(name = "Old car"))

        assertEquals("Old car", said)
        assertEquals(52.1, shade.now!!.parking.place.latitude, 0.0)
        assertEquals(1, shade.loud)
    }

    @Test
    fun aWithdrawnParkingTakesItAway() = runTest {
        track("Red car")
        record { stay(20).drive(10).stay(20) }

        pins.remove(checkNotNull(shade.pinId))

        assertNull(shade.now)
    }

    @Test
    fun oneThatWasSwipedAwayStaysAway() = runTest {
        val car = track("Red car")
        record { stay(20).drive(10).stay(20) }
        shade.now = null

        vehicles.update(car.copy(name = "Old car"))
        record { stay(20) }

        assertNull(shade.now)
    }

    @Test
    fun aRestartOfTheProcessSaysNothingAgain() = runTest {
        track("Red car")
        record { stay(20).drive(10).stay(10) }
        shade.now = null

        restart()
        record { stay(20) }

        assertNull(shade.now)
    }

    @Test
    fun afterARestartItStillFollowsItsParking() = runTest {
        track("Red car")
        record { stay(20).drive(10).stay(10) }

        restart()
        record { drive(6) }

        assertNull(shade.now)
    }

    @Test
    fun aTripThatEndedJustBeforeTheAppCameBackIsAnnouncedAndAnOlderOneIsNot() = runTest {
        for ((minutes, count) in listOf(15 to 1, 90 to 0)) {
            val day = ParkingAnnouncerTest()
            day.track("Red car")
            day.record(looks = false) { stay(20).drive(10).stay(minutes) }

            day.restart()

            assertEquals("the pin is there", 1, day.pins.parked.size)
            assertEquals("$minutes", count, day.shade.all.size)
        }
    }

    @Test
    fun whatARestoreOrAChangedClassBringsBackIsNotAnnounced() = runTest {
        track("Red car")
        record(looks = false) { stay(20).drive(10).stay(15) }

        keeper.startOver()
        assertEquals(1, pins.parked.size)
        assertNull(shade.now)

        record { stay(20).drive(10).walk(3).stay(20) }
        assertEquals("the next trip is", 1, shade.loud)
    }

    @Test
    fun afterDamageTheOldOneGoesAndTheRestoredPinsBringNone() = runTest {
        track("Red car")
        record { stay(20).drive(10).walk(3).stay(10) }
        process.cancel()
        val restored = pins.stored
        val empty = FakeParkPinRepository(FakeVehicleRepository())
        val emptyLocs = FakeLocRepository()
        val lost = OwnData(emptyLocs, estimates, FakeParkingMarkRepository(clock::millis), settings, FakeClassCorrectionRepository())
        val finder = ParkingFinder(lost, empty, FakeVehicleRepository(), clock, Dispatchers.Unconfined)
        val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
        val afterwards = ParkingAnnouncer(finder, empty, emptyLocs.observeLatest(), settings, clock, shade, scope)
        val newKeeper = testParkPinKeeper(emptyLocs, estimates, empty, settings, clock, onNewPins = { afterwards.announce(it) })
        assertNull("its pin is not in the new database", shade.now)

        locs.observeAll().first().forEach { emptyLocs.save(it) }
        restored.dropLast(1).forEach(empty::addPin) // the copy is from before the last pin was set
        newKeeper.startOver()

        assertEquals(1, empty.parked.size)
        assertEquals("only the one from before the damage", 1, shade.all.size)
    }

    @Test
    fun aGuessIsAnnouncedQuietlyAndOnlyWhileNothingIsTracked() = runTest {
        record { stay(20).drive(10).stay(20) }
        assertEquals(listOf(true), shade.all.map { it.quiet })

        val day = ParkingAnnouncerTest()
        day.track("Bicycle of Kim", Transport.BICYCLE)
        day.record { stay(20).drive(10).stay(20) }
        assertEquals("the bus", 2, day.pins.parked.size)
        assertNull(day.shade.now)
    }

    @Test
    fun aGuessThatHomeDoesNotShowIsNotAnnounced() = runTest {
        settings.set(SettingKeys.PINS_SHOW_GUESSES, false)

        record { stay(20).drive(10).stay(20) }

        assertNull(shade.now)
    }

    @Test
    fun turnedOffItIsNotThereAndGoes() = runTest {
        track("Red car")
        record { stay(20).drive(10).stay(20) }

        settings.set(SettingKeys.PINS_NOTIFY, false)
        assertNull(shade.now)

        record { drive(10).stay(20) }
        assertNull(shade.now)
    }

    @Test
    fun aPinThatTheUserSetSaysNothing() = runTest {
        track("Red car")
        pins.addPin(pins.stored.single().copy(id = 9, timeMillis = clock.millis(), isSet = true))
        pins.apply(PinChanges(mapOf(1L to clock.millis()), emptySet(), emptyList()))
        record { stay(30) }

        assertEquals(PinRemoval.By.TRIP, pins.stored.first().removal?.by)
        assertNull(shade.now)
    }
}
