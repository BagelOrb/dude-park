package com.bagelorb.dudepark.core.pins

import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.model.ActivityClass
import com.bagelorb.dudepark.core.model.ActivityType
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.set
import com.bagelorb.dudepark.core.testing.FakeActivityEstimateRepository
import com.bagelorb.dudepark.core.testing.FakeClassCorrectionRepository
import com.bagelorb.dudepark.core.testing.FakeLocRepository
import com.bagelorb.dudepark.core.testing.FakeParkPinRepository
import com.bagelorb.dudepark.core.testing.FakeParkingMarkRepository
import com.bagelorb.dudepark.core.testing.SimulatedLog
import com.bagelorb.dudepark.core.testing.TestClock
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinKeeper
import com.bagelorb.dudepark.core.testing.testSettingsRepository
import com.bagelorb.dudepark.domain.detection.distanceMeters
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The pins of simulated days, recorded loc by loc as tracking does. */
@Category(TestKind.Logic::class)
class ParkPinKeeperTest {
    private val locs = FakeLocRepository()
    private val estimates = FakeActivityEstimateRepository()
    private val pins = FakeParkPinRepository()
    private val marks = FakeParkingMarkRepository()
    private val corrections = FakeClassCorrectionRepository()
    private val settings = testSettingsRepository()
    private var log = SimulatedLog()
    private val clock = TestClock(log.now)
    private var keeper = keeper()

    private fun keeper(from: LocRepository = locs, errors: MutableList<Throwable>? = null) =
        if (errors == null) {
            testParkPinKeeper(from, estimates, pins, settings, clock, marks, corrections)
        } else {
            testParkPinKeeper(from, estimates, pins, settings, clock, marks, corrections) { _, error -> errors += error }
        }

    /** Records what [block] adds to the log, with a look after each loc. */
    private suspend fun record(block: SimulatedLog.() -> Unit) {
        val locsBefore = log.locs.size
        val estimatesBefore = log.estimates.size
        log.block()
        val news = log.estimates.drop(estimatesBefore).associateBy { it.time }
        log.locs.drop(locsBefore).forEach { loc ->
            clock.advance(Duration.between(clock.instant(), loc.time))
            news[loc.time]?.let { estimates.save(it) }
            locs.save(loc)
            keeper.lookSoon()
        }
        clock.advance(Duration.between(clock.instant(), log.now))
    }

    private suspend fun stopTracking() = keeper.onTrackingStopped()

    /** The process died: the keeper remembers nothing. */
    private fun restart() {
        keeper = keeper()
    }

    private fun ParkPin.metersFrom(east: Double, north: Double = 0.0) =
        distanceMeters(latitude, longitude, SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(east))

    private fun assertParked(vararg expected: Pair<Transport, Double>) {
        assertEquals(expected.map { it.first }, pins.parked.map { it.transport })
        expected.zip(pins.parked).forEach { (place, pin) -> assertTrue("$pin", pin.metersFrom(place.second) < 100) }
    }

    @Test
    fun aDriveLeavesOneCarPin() = runTest {
        record { stay(20).drive(10).stay(60) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aRideWithoutAnyEstimateLeavesAPin() = runTest {
        record { stay(20, type = null).go(10, 600.0, type = null).stay(60, type = null) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aDriveAndAWalkWithoutAnyEstimateLeaveThePinAtTheCar() = runTest {
        record { stay(20, type = null).go(10, 600.0, type = null).go(5, 0.0, 80.0, type = null).stay(60, type = null) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aLogThatStaysNearOnePlaceIsNotAnalysed() = runTest {
        // Counting the locs before the window is the first thing a look does after deciding to analyse.
        val notCounting = object : LocRepository by locs {
            override suspend fun count(window: TimeWindow): Int = error("analysed")
        }
        keeper = keeper(notCounting)

        record { stay(20).go(1, 100.0, type = ActivityType.IN_VEHICLE).stay(20) }

        assertParked()
    }

    @Test
    fun drivingOffRemovesThePinWithinMinutes() = runTest {
        record { stay(20).drive(10).stay(60).drive(4) }

        assertParked()
    }

    @Test
    fun drivingOffAfterAnyTimeMovesThePin() = runTest {
        for (minutes in listOf(20, 40, 60, 75, 90, 120, 600)) {
            val day = ParkPinKeeperTest()
            day.record { stay(20).drive(10).stay(minutes).drive(20).stay(60) }

            assertEquals("$minutes", 1, day.pins.parked.size)
            assertTrue("$minutes", day.pins.parked.single().metersFrom(18_000.0) < 100)
        }
    }

    @Test
    fun aWholeDayLeavesTheCarAtHomeAndTheBicycleAtTheShop() = runTest {
        record { stay(20).drive(10).walk(5).stay(120).walk(5, northPerMinute = -80.0).drive(10, eastPerMinute = -600.0).stay(60).cycle(8).stay(30) }

        assertParked(Transport.VEHICLE to 0.0, Transport.BICYCLE to 2000.0)
    }

    @Test
    fun aPinStaysForDays() = runTest {
        record { stay(20).drive(10).stay(20).walk(10).stay(3 * 24 * 60) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun stoppingTheTrackingAtTheCarSetsThePin() = runTest {
        record { stay(20).drive(10) }
        stopTracking()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun drivingOnAfterStoppingTheTrackingMovesThePin() = runTest {
        record { stay(20).drive(10) }
        stopTracking()
        record { unrecorded(2, eastMeters = 1200.0).drive(10).stay(20) }

        assertParked(Transport.VEHICLE to 13_200.0)
    }

    /** Rides away from the parked car whose first estimates say something else. */
    private val muddledRides: Map<String, SimulatedLog.() -> Unit> = mapOf(
        "vehicle 1" to { rideAs(1, ActivityType.IN_VEHICLE).cycle(12) },
        "vehicle 2" to { rideAs(2, ActivityType.IN_VEHICLE).cycle(12) },
        "bicycle 3, vehicle 3" to { cycle(3).rideAs(3, ActivityType.IN_VEHICLE).cycle(12) },
        "still 1, vehicle 2" to { rideAs(1, ActivityType.STILL).rideAs(2, ActivityType.IN_VEHICLE).cycle(20) },
    )

    private fun SimulatedLog.rideAs(minutes: Int, type: ActivityType) = go(minutes, 250.0, type = type)

    @Test
    fun aRideTakenForADriveAtFirstLeavesTheCarsPin() = runTest {
        muddledRides.forEach { (name, ride) ->
            val day = ParkPinKeeperTest()
            day.record { stay(20).drive(10).stay(60) }
            day.record { ride() }
            day.record { stay(60) }

            assertEquals(name, listOf(Transport.VEHICLE, Transport.BICYCLE), day.pins.parked.map { it.transport })
        }
    }

    @Test
    fun lookingEveryMinuteEndsWithThePinsOfOneLookAtTheWholeDay() = runTest {
        muddledRides.forEach { (name, ride) ->
            val day = ParkPinKeeperTest()
            day.record { stay(20).drive(10).stay(60).apply(ride).stay(30).walk(4).stay(90).drive(7, -600.0).stay(60) }
            val whole = FakeParkPinRepository()
            testParkPinKeeper(day.locs, day.estimates, whole, settings, day.clock).lookSoon()

            assertEquals(name, whole.parked.map { it.transport }, day.pins.parked.map { it.transport })
            // The end of a trip can move a little while the stop after it grows.
            whole.parked.zip(day.pins.parked).forEach { (one, other) ->
                assertTrue(name, distanceMeters(one.latitude, one.longitude, other.latitude, other.longitude) < 100)
            }
        }
    }

    @Test
    fun trackingRestartedShortlyBeforeArrivingEndsWithThePinAtTheCar() = runTest {
        for (minutes in 1..7) {
            for (gap in 0..2) {
                val day = ParkPinKeeperTest()
                day.record { stay(20).drive(10) }
                day.stopTracking()
                day.record { unrecorded(gap, gap * 600.0).drive(minutes).walk(3).stay(60) }

                assertEquals("$minutes after $gap", 1, day.pins.parked.size)
                assertTrue("$minutes after $gap", day.pins.parked.single().metersFrom((10 + gap + minutes) * 600.0) < 100)
            }
        }
    }

    @Test
    fun aPinSetWhenTrackingStoppedStaysWhenTrackingOrTheAppStartsAgain() = runTest {
        record { stay(20).drive(10) }
        stopTracking()
        record { stay(1) }
        assertParked(Transport.VEHICLE to 6000.0)
        restart()
        keeper.lookSoon()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aDriveWhoseEstimatesComeInLateGetsItsPin() = runTest {
        log.stay(20).drive(10).stay(7)
        log.locs.forEach { loc ->
            clock.advance(Duration.between(clock.instant(), loc.time))
            locs.save(loc)
            keeper.lookSoon()
        }
        log.estimates.forEach { estimates.save(it) }
        record { stay(1) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aWalkBesideTheDriveMovesThePinNoFurtherThanItWasTakenForDriving() = runTest {
        for (lag in 0..2) {
            for (minutes in 1..8) {
                // On foot in the last minute only, or never, looks like slow parking: the known limit in docs/specs/park-pins.md.
                if (lag > 0 && minutes > 1 && minutes - lag <= 1) continue
                val day = ParkPinKeeperTest()
                val late = minOf(lag, minutes)
                fun SimulatedLog.walkTakenForADriveAtFirst(north: Double) =
                    go(late, 0.0, north, ActivityType.IN_VEHICLE).walk(minutes - late, north)
                day.record { stay(20).drive(10).walkTakenForADriveAtFirst(80.0).stay(60) }

                assertTrue("$minutes, $lag late: ${day.pins.parked}", day.pins.parked.single().metersFrom(6000.0) < 20 + 80 * late)

                day.record { walk(minutes, -80.0).drive(10).stay(60) }

                assertEquals("$minutes, $lag late", 1, day.pins.parked.size)
            }
        }
    }

    @Test
    fun aSlowFirstOrLastPartOfARideIsNoWalk() = runTest {
        val slowParts = listOf(1 to 20.0, 1 to 60.0, 1 to 110.0, 2 to 60.0, 4 to 110.0)
        for (back in listOf(1, -1)) {
            for ((minutes, pace) in slowParts) {
                val day = ParkPinKeeperTest()
                fun SimulatedLog.slowly(direction: Int) = drive(minutes, direction * pace)
                day.record { stay(20).drive(10).slowly(1).stay(90) }
                val name = "$minutes min at $pace, then $back"

                assertTrue(name, day.pins.parked.single().metersFrom(6000 + minutes * pace) < 50)

                day.record { slowly(back).drive(10, back * 600.0).slowly(back).stay(60) }

                assertEquals(name, 1, day.pins.parked.size)
            }
        }
    }

    @Test
    fun aWalkAfterSlowParkingLeavesThePinAtTheCar() = runTest {
        for ((minutes, pace) in listOf(1 to 110.0, 2 to 60.0, 2 to 110.0, 4 to 110.0)) {
            for (walk in 3..6) {
                val day = ParkPinKeeperTest()
                val name = "$minutes min at $pace, $walk walking"
                day.record { stay(20).drive(12).drive(minutes, pace).walk(walk).stay(40) }

                assertTrue("$name: ${day.pins.parked}", day.pins.parked.single().metersFrom(7200 + minutes * pace) < 100)

                day.record { walk(walk, -80.0).drive(12).stay(60) }

                assertEquals(name, 1, day.pins.parked.size)
            }
        }
    }

    /** Minutes of running and the pace in metres a minute. */
    private val runs = listOf(4 to 130.0, 5 to 170.0, 8 to 170.0)

    @Test
    fun aRunAfterParkingLeavesThePinAtTheCar() = runTest {
        for ((minutes, pace) in runs) {
            val day = ParkPinKeeperTest()
            day.record { stay(20).drive(10).go(minutes, 0.0, pace, ActivityType.RUNNING).stay(60) }

            val pin = day.pins.parked.single()
            assertTrue("$minutes min at $pace: ${pin.metersFrom(6000.0)} m", pin.metersFrom(6000.0) < 100)
        }
    }

    @Test
    fun drivingOffAfterARunThereAndBackLeavesNoPinAlongTheRoute() = runTest {
        for ((minutes, pace) in runs) {
            val day = ParkPinKeeperTest()
            fun SimulatedLog.run(north: Double) = go(minutes, 0.0, north, ActivityType.RUNNING)
            day.record { stay(20).drive(10).run(pace).run(-pace).drive(10).stay(60) }

            val name = "$minutes min at $pace: ${day.pins.parked}"
            assertEquals(name, 1, day.pins.parked.size)
            assertTrue(name, day.pins.parked.single().metersFrom(12_000.0) < 100)
        }
    }

    @Test
    fun walkingPastTheCarToRideFromSomewhereElseAfterAWaitKeepsItsPin() = runTest {
        for (wait in listOf(10, 30)) {
            val day = ParkPinKeeperTest()
            // Eight minutes past the car, a wait, then a bus.
            day.record { stay(20).drive(10).walk(3).stay(60).walk(11, -80.0).stay(wait).drive(10).stay(60) }

            assertTrue("$wait: ${day.pins.parked}", day.pins.parked.any { it.metersFrom(6000.0) < 100 })
        }
    }

    /** A day of its own, whose locs carry speeds if [speeds]. */
    private fun day(speeds: Boolean) = ParkPinKeeperTest().also { it.log = SimulatedLog(recordsSpeeds = speeds) }

    private fun ParkPinKeeperTest.metersFromHere(pin: ParkPin) = pin.metersFrom(log.east, log.north)

    /** How the log of a ride can look: with Google's estimates or without, and with recorded speeds or without. */
    private enum class Recorded(val estimates: Boolean, val speeds: Boolean) {
        ESTIMATES(true, false),
        SPEEDS_TOO(true, true),
        NO_ESTIMATES(false, false),
        SPEEDS_ONLY(false, true),
    }

    /** A vehicle arriving slowly: what takes it there, what Google says, and its pace in metres a minute. */
    private data class Arrival(val name: String, val lead: SimulatedLog.() -> Unit, val type: ActivityType, val pace: Double)

    private val arrivals = listOf(
        Arrival("bicycle", {}, ActivityType.ON_BICYCLE, 250.0),
        Arrival("crawling car", { drive(10) }, ActivityType.IN_VEHICLE, 200.0),
    )

    /**
     * The pin of what arrived is at where it is now, and it is the only one. Without estimates a car at bicycle speed is taken for a
     * bicycle (the known limit in docs/specs/activity-classification.md): a pin is there then, beside the car's earlier one.
     */
    private fun ParkPinKeeperTest.assertParkedHere(name: String, arrival: Arrival, recorded: Recorded) {
        val here = pins.parked.filter { metersFromHere(it) < 50 }
        assertEquals("$name: ${pins.parked}", 1, here.size)
        if (recorded.estimates || arrival.type == ActivityType.ON_BICYCLE) assertEquals("$name: ${pins.parked}", 1, pins.parked.size)
    }

    @Test
    fun oneWrongWalkingEstimateShortlyBeforeParkingLeavesThePinAtTheParkingPlace() = runTest {
        for (arrival in arrivals) {
            for (before in listOf(1, 2, 4)) {
                for (recorded in Recorded.entries) {
                    val day = day(recorded.speeds)
                    val still = ActivityType.STILL.takeIf { recorded.estimates }
                    val type = arrival.type.takeIf { recorded.estimates }
                    // Without estimates there is no wrong one either: the ride alone.
                    val wrong = ActivityType.WALKING.takeIf { recorded.estimates }
                    day.record {
                        stay(20, still)
                        arrival.lead(this)
                        go(9 - before, arrival.pace, type = type).go(1, arrival.pace, type = wrong).go(before, arrival.pace, type = type)
                        stay(60, still)
                    }
                    val name = "${arrival.name}, wrong $before min before, $recorded"
                    day.assertParkedHere(name, arrival, recorded)

                    day.record { go(10, arrival.pace, type = type).stay(60, still) }

                    day.assertParkedHere("$name, then on", arrival, recorded)
                }
            }
        }
    }

    @Test
    fun ridingOffSlowlyAfterWalkingBackLeavesOneBicyclePin() = runTest {
        for (pace in listOf(150.0, 180.0, 200.0)) {
            for (recorded in Recorded.entries) {
                val day = day(recorded.speeds)
                fun type(type: ActivityType) = type.takeIf { recorded.estimates }
                day.record {
                    stay(20, type(ActivityType.STILL)).go(10, 250.0, type = type(ActivityType.ON_BICYCLE))
                    go(6, 0.0, 80.0, type(ActivityType.WALKING)).stay(30, type(ActivityType.STILL))
                    go(6, 0.0, -80.0, type(ActivityType.WALKING)).go(10, pace, type = type(ActivityType.ON_BICYCLE))
                    stay(60, type(ActivityType.STILL))
                }
                val name = "$pace, $recorded: ${day.pins.parked}"

                assertEquals(name, 1, day.pins.parked.size)
                // At 9 km/h only Google tells a ride from a run: without it the bicycle was walked, and its pin stays where it was.
                val isSeen = recorded.estimates || pace > 150
                if (isSeen) assertTrue(name, day.metersFromHere(day.pins.parked.single()) < 50)
            }
        }
    }

    /** One minute of a journey: how far it goes, and what Google would say at once. */
    private data class Minute(val east: Double, val north: Double, val type: ActivityType)

    private fun minutes(count: Int, east: Double, north: Double, type: ActivityType) = List(count) { Minute(east, north, type) }

    /** Records [journey] with each estimate [lateBy] minutes behind what the phone did. */
    private suspend fun ParkPinKeeperTest.recordLate(journey: List<Minute>, lateBy: Int) = record {
        journey.forEachIndexed { index, minute -> go(1, minute.east, minute.north, journey[maxOf(0, index - lateBy)].type) }
    }

    /** Ride east, walk north and stay, walk back, ride home. */
    private fun thereAndBack(ride: ActivityType, pace: Double): List<Minute> {
        val still = ActivityType.STILL
        val walking = ActivityType.WALKING
        return minutes(20, 0.0, 0.0, still) + minutes(10, pace, 0.0, ride) + minutes(6, 0.0, 80.0, walking) +
            minutes(40, 0.0, 0.0, still) + minutes(6, 0.0, -80.0, walking) + minutes(10, -pace, 0.0, ride) + minutes(60, 0.0, 0.0, still)
    }

    private suspend fun assertOnePinAtHomeAfterThereAndBack(lateBy: Int) {
        val rides = listOf(
            ActivityType.IN_VEHICLE to 200.0,
            ActivityType.IN_VEHICLE to 600.0,
            ActivityType.ON_BICYCLE to 150.0,
            ActivityType.ON_BICYCLE to 200.0,
            ActivityType.ON_BICYCLE to 250.0,
        )
        for ((ride, pace) in rides) {
            val day = ParkPinKeeperTest()

            day.recordLate(thereAndBack(ride, pace), lateBy)

            val name = "$ride at $pace, $lateBy min late: ${day.pins.parked}"
            assertEquals(name, 1, day.pins.parked.size)
            assertTrue(name, day.metersFromHere(day.pins.parked.single()) < 100)
        }
    }

    @Test
    fun ridingOffTakesThePinWhenEveryEstimateIsOneMinuteLate() = runTest { assertOnePinAtHomeAfterThereAndBack(lateBy = 1) }

    @Test
    fun ridingOffTakesThePinWhenEveryEstimateIsTwoMinutesLate() = runTest { assertOnePinAtHomeAfterThereAndBack(lateBy = 2) }

    /** Park the car, walk off, come back past it to a stop [minutesPast] minutes on, and ride a bus from there. */
    private suspend fun ParkPinKeeperTest.boardABusPastTheCar(minutesPast: Int) = record {
        stay(20).drive(10).walk(8).stay(30)
        walk(8 + minutesPast, -80.0).drive(10, 500.0).stay(30)
    }

    @Test
    fun boardingABusEightMinutesPastTheCarKeepsItsPin() = runTest {
        boardABusPastTheCar(minutesPast = 8)

        assertTrue("${pins.parked}", pins.parked.any { it.metersFrom(6000.0) < 100 })
        assertEquals("${pins.parked}", 2, pins.parked.size)
    }

    /** The bus can have been the car, a pin or a start being somewhat off: riding off from there takes the pin. */
    @Test
    fun boardingABusUpToThreeMinutesPastTheCarTakesItsPin() = runTest {
        for (minutes in listOf(1, 3)) {
            val day = ParkPinKeeperTest()
            day.boardABusPastTheCar(minutesPast = minutes)

            assertEquals("$minutes: ${day.pins.parked}", 1, day.pins.parked.size)
        }
    }

    private fun addPinAt(east: Double, vehicle: Vehicle? = null, isSet: Boolean = false) = pins.addPin(
        ParkPin(
            100 + east.toLong(), 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east), Transport.VEHICLE, 0,
            vehicle = vehicle, isSet = isSet,
        ),
    )

    private val myCar = Vehicle(9, Transport.VEHICLE, 0, "Red car")

    private fun assertMyCarAt(east: Double) {
        val mine = pins.parked.single { it.vehicle?.id == myCar.id }
        assertTrue("$mine", mine.metersFrom(east) < 100)
    }

    @Test
    fun drivingOffTakesOnlyTheClosestOfTwoPinsAlsoAfterARestart() = runTest {
        addPinAt(east = -400.0)
        pins.addPin(ParkPin(98, 0, SimulatedLog.latitudeOf(250.0), SimulatedLog.longitudeOf(0.0), Transport.VEHICLE, 0))
        record { stay(20).drive(10).stay(60) }
        restart()
        keeper.lookSoon()

        assertParked(Transport.VEHICLE to -400.0, Transport.VEHICLE to 6000.0)
    }

    /** Records without a look on the way, as when the pins were switched off or the looks failed. */
    private suspend fun recordUnseen(block: SimulatedLog.() -> Unit) {
        settings.set(SettingKeys.PINS_AUTOMATIC, false)
        record(block)
        settings.set(SettingKeys.PINS_AUTOMATIC, true)
    }

    @Test
    fun aDriveOffFirstSeenTogetherWithTheDriveBeforeItTakesOnePin() = runTest {
        addPinAt(east = 0.0)
        addPinAt(east = 6350.0)
        recordUnseen { stay(20).drive(10).stay(60).drive(4) }
        record { drive(16).stay(60) }

        assertParked(Transport.VEHICLE to 6350.0, Transport.VEHICLE to 18_000.0)
    }

    @Test
    fun twoDrivesFirstSeenTogetherMoveMyCar() = runTest {
        addPinAt(east = 0.0, myCar)
        recordUnseen { stay(20).drive(10).stay(60).drive(4) }
        record { drive(16).stay(60) }

        assertMyCarAt(18_000.0)
        assertEquals(1, pins.parked.size)
    }

    @Test
    fun myCarFollowsItsDrivesAllDayAndABusFromElsewhereLeavesAGuess() = runTest {
        addPinAt(east = 0.0, myCar, isSet = true)
        record { stay(20).drive(10).stay(60) }
        assertMyCarAt(6000.0)

        record { drive(10).walk(12).stay(60) }
        assertMyCarAt(12_000.0)

        record { drive(10).stay(60) }
        restart()
        keeper.lookSoon()
        assertMyCarAt(12_000.0)
        assertEquals(listOf(null), pins.parked.filter { it.vehicle?.id != myCar.id }.map { it.trackedVehicle })
    }

    @Test
    fun aBusThatStopsBesideMyCarLeavesItWhereItIs() = runTest {
        addPinAt(east = 6000.0, myCar)
        record { stay(20).drive(10).stay(60) }

        assertMyCarAt(6000.0)
        assertEquals("not moved to where the bus stopped", 0L, pins.parked.first { it.vehicle?.id == myCar.id }.timeMillis)
    }

    @Test
    fun aDriveAfterTheTrackingWasStoppedOnTheWayStillMovesMyCar() = runTest {
        addPinAt(east = 0.0, myCar)
        record { stay(20).drive(10) }
        stopTracking()
        restart()
        record { unrecorded(2, eastMeters = 1200.0).drive(10).stay(60) }

        assertMyCarAt(13_200.0)
    }

    @Test
    fun aRestartNeitherRepeatsNorForgetsPins() = runTest {
        record { stay(20).drive(10).stay(20) }
        val before = pins.stored
        restart()
        keeper.lookSoon()
        record { stay(5) }
        assertEquals(before, pins.stored)

        record { drive(5) }
        assertParked()
    }

    @Test
    fun aTripThatEndedWhileTheAppWasGoneGetsItsPinAtTheStart() = runTest {
        record { stay(20).drive(10) }
        restart()
        clock.advance(Duration.ofHours(3))
        keeper.lookSoon()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aPinTheUserDeletedDoesNotComeBack() = runTest {
        record { stay(20).drive(10).stay(20) }
        pins.remove(pins.parked.single().id)
        record { stay(60) }
        restart()
        keeper.lookSoon()

        assertParked()
    }

    @Test
    fun deletingAPinDoesNotBringBackTheOneItReplaced() = runTest {
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0))
        record { stay(20).drive(10).stay(20) }
        pins.remove(pins.parked.single().id)
        record { stay(60) }

        assertParked()
    }

    @Test
    fun startingAgainAfterAStopDoesNotBringBackThePinTheNewOneReplaced() = runTest {
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0))
        record { stay(20).drive(10) }
        stopTracking()
        restart()
        keeper.lookSoon()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun waitingNearAnotherPinOnTheWayRemovesNothing() = runTest {
        // A car stands halfway a bus ride that waits there for four minutes; every later look sees less of that ride.
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0))
        record { stay(20).drive(10).stay(3, ActivityType.IN_VEHICLE).drive(10).stay(90) }

        assertParked(Transport.VEHICLE to 6000.0, Transport.VEHICLE to 12_000.0)
    }

    @Test
    fun aTunnelLeavesNoPinAtItsEntrance() = runTest {
        record { stay(20).drive(10).unrecorded(12, eastMeters = 7000.0).drive(10).stay(30) }

        assertParked(Transport.VEHICLE to 19_000.0)
    }

    @Test
    fun nothingHappensWhenSwitchedOff() = runTest {
        settings.set(SettingKeys.PINS_AUTOMATIC, false)
        record { stay(20).drive(10).stay(20) }

        assertEquals(emptyList<ParkPin>(), pins.stored)
    }

    @Test
    fun theSettingsDecideHowLongAStopIs() = runTest {
        settings.set(SettingKeys.PINS_MIN_STOP_MINUTES, 30)
        record { stay(20).drive(10).stay(20) }
        assertParked()

        record { stay(15) }
        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun switchingOffTheMergingOnTheMapChangesNothing() = runTest {
        settings.set(SettingKeys.MAP_MERGE_STATIONARY, false)
        record { stay(20).drive(10).stay(20) }

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aFailureIsLoggedAndNotThrown() = runTest {
        val errors = mutableListOf<Throwable>()
        record { stay(20).drive(10) }
        val broken = object : LocRepository by locs {
            override fun observeBetween(window: TimeWindow) = error("disk full")
        }

        keeper(broken, errors).onTrackingStopped()

        assertEquals(listOf("disk full"), errors.map { it.message })
    }

    @Test
    fun pinsAreLinkedAlsoWhenTheLogCannotBeRead() = runTest {
        record { stay(20).drive(10) }
        val broken = object : LocRepository by locs {
            override fun observeBetween(window: TimeWindow) = error("disk full")
        }
        addPinAt(east = 0.0)

        keeper(broken, mutableListOf()).onTrackingStopped()

        assertEquals(listOf(false), pins.stored.map { it.vehicle?.isTracked })
    }

    @Test
    fun aRestoredPinThatWasLeftSinceGoesAgain() = runTest {
        record { stay(20).drive(10).stay(120) }
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), Transport.VEHICLE, 0))
        keeper.startOver()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun aRestoredPinGivesItsVehicleToTheOneThatWasLeftSince() = runTest {
        record { stay(20).drive(10).stay(120) }
        val volvo = Vehicle(7, Transport.VEHICLE, 0, "Volvo")
        pins.addPin(ParkPin(99, 0, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(0.0), Transport.VEHICLE, 0, vehicle = volvo))
        keeper.startOver()

        assertParked(Transport.VEHICLE to 6000.0)
        assertEquals(volvo, pins.parked.single().vehicle)
    }

    @Test
    fun theHistoryFromBeforeIsLinkedToTheCarThatWasNamedAlsoWhenSwitchedOff() = runTest {
        settings.set(SettingKeys.PINS_AUTOMATIC, false)
        val volvo = Vehicle(7, Transport.VEHICLE, 0, "Volvo")
        fun parking(id: Long, east: Double, taken: Long?, vehicle: Vehicle? = null) =
            ParkPin(id, id * 10, SimulatedLog.latitudeOf(0.0), SimulatedLog.longitudeOf(east), Transport.VEHICLE, 0, taken?.let { PinRemoval(it, PinRemoval.By.TRIP) }, vehicle)
        listOf(parking(1, 0.0, taken = 15), parking(2, 6000.0, taken = 25), parking(3, 0.0, taken = null, volvo)).forEach(pins::addPin)

        keeper.lookSoon()

        assertEquals(listOf(volvo, volvo, volvo), pins.stored.map { it.vehicle })
    }

    @Test
    fun aDriveLeavesTheCarWithTheVehicleItHadWhereItLeft() = runTest {
        record { stay(20).drive(10).stay(60).drive(10).stay(60) }

        assertEquals(2, pins.stored.size)
        assertEquals("nothing is known about it", listOf(false), pins.stored.map { it.vehicle }.distinct().map { it?.isTracked })
    }

    @Test
    fun aRestartLeavesTheCarBesideOneThatLeftAlone() = runTest {
        for ((id, north) in listOf(98L to 0.0, 99L to 60.0)) {
            val vehicle = Vehicle(id, Transport.VEHICLE, 0)
            pins.addPin(ParkPin(id, id, SimulatedLog.latitudeOf(north), SimulatedLog.longitudeOf(6000.0), Transport.VEHICLE, 0, vehicle = vehicle))
        }
        record { stay(20).drive(10).stay(40).drive(10).stay(120) }
        assertEquals(listOf(98L, 99L), pins.parked.mapNotNull { it.trackedVehicle?.id }.sorted())

        restart()
        record { stay(5) }

        assertEquals(listOf(98L, 99L), pins.parked.mapNotNull { it.trackedVehicle?.id }.sorted())
    }

    @Test
    fun stoppingDoesNotWaitForALookThatIsStillGoing() = runTest {
        record { stay(20).drive(10) }
        var isFirst = true
        val stuck = object : LocRepository by locs {
            override fun observeBetween(window: TimeWindow) =
                if (isFirst) {
                    flow {
                        isFirst = false
                        awaitCancellation()
                    }
                } else {
                    locs.observeBetween(window)
                }
        }
        val slow = keeper(stuck)
        slow.lookSoon()
        slow.onTrackingStopped()

        assertParked(Transport.VEHICLE to 6000.0)
    }

    @Test
    fun mergingABicycleRideIntoTheDriveAfterItTakesItsPinAwayAndUndoBringsItBack() = runTest {
        record { stay(20).drive(10).stay(60).cycle(10).drive(10).stay(60) }
        val before = pins.parked.map { it.transport to it.timeMillis }
        assertTrue("$before", before.any { it.first == Transport.BICYCLE })
        val start = log.locs.first().time.toEpochMilli()

        val correction = corrections.add(start + 89 * 60_000L, start + 100 * 60_000L, ActivityClass.VEHICLE)
        keeper.onClassesChanged(correction.startMillis)

        assertParked(Transport.VEHICLE to 14_500.0)

        corrections.delete(correction.id)
        keeper.onClassesChanged(correction.startMillis)

        assertEquals(before, pins.parked.map { it.transport to it.timeMillis })
    }

    @Test
    fun undoingAMergeWhileALookIsStillWorkingItOutBringsThePinsBack() = runTest {
        record { stay(20).drive(10).stay(60).cycle(10).drive(10).stay(180) }
        val before = pins.parked.map { it.transport to it.timeMillis }
        assertTrue("$before", before.any { it.first == Transport.BICYCLE })
        val start = log.locs.first().time.toEpochMilli()
        val gate = CompletableDeferred<Unit>()
        // Counting the locs before the window comes after reading the corrections.
        keeper = keeper(
            object : LocRepository by locs {
                override suspend fun count(window: TimeWindow): Int {
                    gate.await()
                    return locs.count(window)
                }
            },
        )

        val correction = corrections.add(start + 89 * 60_000L, start + 100 * 60_000L, ActivityClass.VEHICLE)
        keeper.onClassesChanged(correction.startMillis)
        corrections.delete(correction.id)
        keeper.onClassesChanged(correction.startMillis)
        gate.complete(Unit)

        assertEquals(before, pins.parked.map { it.transport to it.timeMillis })
    }
}
