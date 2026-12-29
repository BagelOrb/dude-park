package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import java.time.Duration
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** What trips do to the pins. Times are minutes; places are metres north of one point. */
@Category(TestKind.Logic::class)
class PinChangesTest {
    private val rules = ParkPinRules(
        minTripMeters = 300.0, nearMeters = 100.0, takeMeters = 500.0, minStop = Duration.ofMinutes(5),
        maxGap = Duration.ofMinutes(5), maxBridgeGap = Duration.ofMinutes(30), walkMetersPerMinute = 120.0, runMetersPerMinute = 300.0,
        estimateLag = Duration.ofMinutes(3), lateStartWalk = Duration.ofMinutes(1),
    )

    private fun place(north: Int) = Place(52.0 + north / 111_195.0, 5.0)

    private fun trip(from: Int, to: Int, start: Int?, end: Int, transport: Transport = Transport.VEHICLE, ended: Boolean = true) =
        Trip(transport, listOfNotNull(start).map(::place), from * 60_000L, place(end), to * 60_000L, ended)

    private fun pin(id: Long, minute: Int, north: Int, transport: Transport = Transport.VEHICLE, removed: Int? = null, by: PinRemoval.By = PinRemoval.By.USER) =
        ParkPin(id, minute * 60_000L, place(north).latitude, place(north).longitude, transport, 0, removed?.let { PinRemoval(it * 60_000L, by) })

    /** [since] is the minute from which decisions are open. */
    private fun changes(pins: List<ParkPin>, vararg trips: Trip, since: Int = 1000) =
        pinChanges(pins, trips.toList(), rules, OpenPeriod(0, since * 60_000L))

    private fun added(minute: Int, north: Int, transport: Transport = Transport.VEHICLE, taken: Int? = null) =
        NewPin(transport, minute * 60_000L, place(north), taken?.let { it * 60_000L })

    @Test
    fun anEndedTripLeavesAPinAtItsEnd() {
        assertEquals(PinChanges(emptyMap(), emptySet(), listOf(added(20, 5000))), changes(emptyList(), trip(10, 20, 0, 5000)))
    }

    @Test
    fun aTripThatGoesOnLeavesNoPin() {
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(emptyList(), trip(10, 20, 0, 5000, ended = false)))
    }

    @Test
    fun aTripStartingNearAPinRemovesItWhileStillGoing() {
        val pins = listOf(pin(1, 5, 60), pin(2, 6, 3000))

        assertEquals(PinChanges(mapOf(1L to 10 * 60_000L), emptySet(), emptyList()), changes(pins, trip(10, 20, 0, 5000, ended = false)))
    }

    @Test
    fun aTripTakesOnlyTheClosestPin() {
        val pins = listOf(pin(1, 5, -300), pin(2, 6, 200), pin(3, 7, 400))

        assertEquals(setOf(2L), changes(pins, trip(10, 20, 0, 5000, ended = false)).removed.keys)
    }

    @Test
    fun ofTwoPinsTheOneClosestToTheLikeliestStartGoes() {
        val trip = trip(10, 20, 0, 5000, ended = false).let { it.copy(starts = it.starts + place(-200)) }

        assertEquals(setOf(2L), changes(listOf(pin(1, 5, -190), pin(2, 6, 60)), trip).removed.keys)
    }

    @Test
    fun aPinJustOutsideTheDistanceStays() {
        assertEquals(emptyMap<Long, Long>(), changes(listOf(pin(1, 5, 530)), trip(10, 20, 0, 5000, ended = false)).removed)
    }

    @Test
    fun aTripWhosePinIsGoneForGoodTakesNoOther() {
        // Looked at again after a restart: what the trip took is final, and the next closest pin is another car's.
        val pins = listOf(pin(1, 5, 60, removed = 10, by = PinRemoval.By.TRIP), pin(2, 6, 300), pin(3, 20, 5000))

        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(pins, trip(10, 20, 0, 5000)))
    }

    @Test
    fun aPinTheUserRemovedDuringTheTripWasTheOneToTake() {
        val pins = listOf(pin(1, 5, 60, removed = 12), pin(2, 6, 300))

        assertEquals(emptyMap<Long, Long>(), changes(pins, trip(10, 20, 0, 5000, ended = false)).removed)
    }

    @Test
    fun aPinTheUserRemovedBeforeTheTripDoesNotCount() {
        val pins = listOf(pin(1, 5, 60, removed = 8), pin(2, 6, 300))

        assertEquals(setOf(2L), changes(pins, trip(10, 20, 0, 5000, ended = false)).removed.keys)
    }

    @Test
    fun aRideLeavesTheCarsPinAlone() {
        val changes = changes(listOf(pin(1, 5, 0)), trip(10, 20, 0, 5000, Transport.BICYCLE))

        assertEquals(PinChanges(emptyMap(), emptySet(), listOf(added(20, 5000, Transport.BICYCLE))), changes)
    }

    @Test
    fun anUnknownStartRemovesNothing() {
        assertEquals(emptyMap<Long, Long>(), changes(listOf(pin(1, 5, 0)), trip(10, 20, null, 5000)).removed)
    }

    @Test
    fun lookingAtTheSameTripAgainChangesNothing() {
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(listOf(pin(1, 21, 5010)), trip(10, 20, 0, 5000)))
    }

    @Test
    fun aRemovedPinDoesNotComeBack() {
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(listOf(pin(1, 20, 5000, removed = 25)), trip(10, 20, 0, 5000)))
    }

    @Test
    fun thereAndBackLeavesOnePinAtHome() {
        val changes = changes(listOf(pin(1, 5, 0)), trip(10, 20, 0, 5000), trip(60, 70, 5020, 10))

        assertEquals(PinChanges(mapOf(1L to 10 * 60_000L), emptySet(), listOf(added(20, 5000, taken = 60), added(70, 10))), changes)
    }

    @Test
    fun aPinInsideATripThatWentOnIsRemoved() {
        val changes = changes(listOf(pin(1, 20, 5000)), trip(10, 40, 0, 9000))

        assertEquals(PinChanges(mapOf(1L to 40 * 60_000L), emptySet(), listOf(added(40, 9000))), changes)
    }

    @Test
    fun aNewPinReplacesOneAtTheSamePlace() {
        val changes = changes(listOf(pin(1, 5, 5050)), trip(100, 120, 0, 5000))

        assertEquals(PinChanges(mapOf(1L to 120 * 60_000L), emptySet(), listOf(added(120, 5000))), changes)
    }

    @Test
    fun aPinTakenByATripThatIsNoLongerThereComesBack() {
        val pins = listOf(pin(1, 5, 0, removed = 10, by = PinRemoval.By.TRIP))

        assertEquals(PinChanges(emptyMap(), setOf(1L), emptyList()), changes(pins, trip(10, 30, 0, 5000, Transport.BICYCLE, ended = false), since = 10))
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(pins, trip(10, 30, 0, 5000, ended = false), since = 10)) // it is there
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(pins, since = 11)) // that long ago is final
    }

    @Test
    fun aPinTheUserRemovedNeverComesBack() {
        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(listOf(pin(1, 5, 0, removed = 10)), since = 0))
    }

    @Test
    fun aRecentPinOfATripThatIsNoLongerThereGoes() {
        assertEquals(mapOf(1L to 20 * 60_000L), changes(listOf(pin(1, 20, 5000)), since = 15).removed)
        assertEquals(emptyMap<Long, Long>(), changes(listOf(pin(1, 20, 5000)), since = 21).removed)
    }

    @Test
    fun aPinSetWhenTrackingStoppedStaysUntilItsTripGoesOn() {
        val pins = listOf(pin(1, 20, 5000))

        assertEquals(PinChanges(emptyMap(), emptySet(), emptyList()), changes(pins, trip(10, 20, 0, 5000, ended = false), since = 10))
        assertEquals(mapOf(1L to 20 * 60_000L), changes(pins, trip(10, 22, 0, 6000, ended = false), since = 10).removed)
        assertEquals(listOf(added(22, 6000)), changes(pins, trip(10, 22, 0, 6000), since = 10).added)
    }

    private fun ParkPin.of(vehicle: Long) = copy(vehicle = Vehicle(vehicle, transport, 0))

    @Test
    fun aTripTakesItsVehicleAlongAlsoOverSeveralTrips() {
        val changes = changes(listOf(pin(1, 5, 0).of(7)), trip(10, 20, 0, 5000), trip(60, 70, 5020, 9000))

        assertEquals(listOf<Long?>(7, 7), changes.added.map { it.vehicleId })
    }

    @Test
    fun aTripWhosePinWasTakenForGoodStillHasItsVehicle() {
        val pins = listOf(pin(1, 5, 0, removed = 10, by = PinRemoval.By.TRIP).of(7))

        assertEquals(listOf<Long?>(7), changes(pins, trip(10, 20, 0, 5000)).added.map { it.vehicleId })
    }

    @Test
    fun aVehicleNamedAtAnEndThatThenShiftsKeepsItsName() {
        val pins = listOf(pin(1, 5, 0, removed = 10, by = PinRemoval.By.TRIP), pin(2, 20, 5000).of(7))

        val changes = changes(pins, trip(10, 21, 0, 5200), since = 10)

        assertEquals(setOf(2L), changes.removed.keys)
        assertEquals(listOf<Long?>(7), changes.added.map { it.vehicleId })
    }

    @Test
    fun twoVehiclesCanStandSideBySide() {
        val pins = listOf(pin(1, 5, 5050).of(8), pin(2, 6, 0).of(7))

        assertEquals(setOf(2L), changes(pins, trip(10, 20, 0, 5000)).removed.keys)
    }

    @Test
    fun aVehicleReplacesItsOwnPinAndOneWithoutAVehicleWhereItArrives() {
        val pins = listOf(pin(1, 3, 5050).of(7), pin(2, 4, 5020), pin(3, 6, 0).of(7))

        assertEquals(setOf(1L, 2L, 3L), changes(pins, trip(10, 20, 0, 5000)).removed.keys)
    }

    @Test
    fun aTripWhosePinIsGoneTakesNoOtherVehiclesPinAtALaterLook() {
        val trips = arrayOf(trip(10, 20, null, 5000), trip(60, 70, 5000, 9000))
        val volvo = pin(1, 3, 5050).of(7)
        val byATrip = pin(2, 20, 5000, removed = 60, by = PinRemoval.By.TRIP).of(8)

        assertTrue(changes(listOf(volvo, byATrip, pin(3, 70, 9000).of(8)), *trips).isEmpty)
        assertTrue(changes(listOf(volvo, pin(2, 20, 5000, removed = 60).of(8)), trips[0]).isEmpty)
        assertTrue("without a vehicle too", changes(listOf(volvo, pin(2, 20, 5000, removed = 60)), trips[0]).isEmpty)
    }

    @Test
    fun aStoredPinGetsTheVehicleThatItsTripTurnsOutToHaveTaken() {
        val pins = listOf(pin(1, 5, 0).of(7), pin(2, 20, 5000, removed = 60, by = PinRemoval.By.TRIP), pin(3, 70, 9000))

        val changes = changes(pins, trip(10, 20, 0, 5000), trip(60, 70, 5000, 9000))

        assertEquals(PinChanges(mapOf(1L to 10 * 60_000L), emptySet(), emptyList(), mapOf(2L to 7L, 3L to 7L)), changes)
    }

    @Test
    fun aVehicleWhosePinWasRemovedOnTheWayIsStillTheOneThatArrives() {
        val pins = listOf(pin(1, 5, 0, removed = 15).of(7), pin(2, 6, 5050).of(8))

        val changes = changes(pins, trip(10, 20, 0, 5000))

        assertTrue(changes.removed.isEmpty())
        assertEquals(listOf<Long?>(7), changes.added.map { it.vehicleId })
    }

    @Test
    fun soIsAVehicleThatNothingWasSaidAbout() {
        val unknown = Vehicle(7, Transport.VEHICLE, 0, isOwn = false)

        assertEquals(listOf<Long?>(7), changes(listOf(pin(1, 5, 0, removed = 15).copy(vehicle = unknown)), trip(10, 20, 0, 5000)).added.map { it.vehicleId })
    }

    /** As a restart does: everything is final and the log is read anew. */
    @Test
    fun aSecondLookAtRandomDaysWithSeveralVehiclesChangesNothing() {
        val unstable = (1..5000).filter { seed ->
            val random = Random(seed)
            val before = List(random.nextInt(4)) { i ->
                pin(i + 1L, i + 1, places.random(random)).let { if (random.nextInt(4) > 0) it.of(random.nextLong(1, 4)) else it }
            }
            val trips = List(random.nextInt(1, 5)) { i -> trip(30 * i + 30, 30 * i + 45, places.random(random), places.random(random)) }
            val stored = before.after(changes(before, *trips.take(random.nextInt(trips.size + 1)).toTypedArray()))
            val userRemoved = stored.map { if (it.removal == null && random.nextInt(8) == 0) it.copy(removal = PinRemoval(200 * 60_000L, PinRemoval.By.USER)) else it }
            val all = userRemoved.after(changes(userRemoved, *trips.toTypedArray()))
            !changes(all, *trips.toTypedArray()).isEmpty
        }
        assertEquals(emptyList<Int>(), unstable)
    }

    private fun ParkPin.movedTo(north: Int) = copy(movedTo = LatLon(place(north).latitude, place(north).longitude))

    @Test
    fun aMovedPinIsTakenFromWhereTheUserPutItAndStaysTheOneOfItsTrip() {
        val there = trip(10, 20, null, 5000)
        val moved = pin(1, 20, 5000).movedTo(5600)

        assertTrue("moving it makes no second pin", changes(listOf(moved), there, since = 10).isEmpty)
        assertEquals(setOf(1L), changes(listOf(moved), there, trip(60, 70, 6000, 9000), since = 10).removed.keys)
        assertEquals("where the app had found it is too far", emptySet<Long>(), changes(listOf(moved.copy(movedTo = null)), there, trip(60, 70, 6000, 9000), since = 10).removed.keys)
    }

    @Test
    fun aPinTheUserAddedSomethingToStaysWhenTheEndOfItsTripShifts() {
        val shifted = trip(10, 21, null, 5200)

        for (told in listOf(pin(1, 20, 5000).movedTo(5010), pin(1, 20, 5000).copy(note = "level 2"), pin(1, 20, 5000).copy(hasPhoto = true))) {
            assertTrue("$told", changes(listOf(told), shifted, since = 10).isEmpty)
        }
        assertEquals(setOf(1L), changes(listOf(pin(1, 20, 5000)), shifted, since = 10).removed.keys)
    }

    @Test
    fun ofTwoPinsOfOneTripTheOneWithDetailsStays() {
        val pins = listOf(pin(1, 21, 5000).copy(note = "level 2"), pin(2, 20, 5000))

        assertEquals(setOf(2L), changes(pins, trip(10, 20, null, 5000), since = 10).removed.keys)
    }

    @Test
    fun namingAPinThatWasReplacedDoesNotBringItBack() {
        val pins = listOf(pin(1, 5, 5050, removed = 60, by = PinRemoval.By.TRIP).of(8), pin(2, 6, 0, removed = 50, by = PinRemoval.By.TRIP).of(7), pin(3, 60, 5000).of(7))

        assertTrue(changes(pins, trip(50, 60, 0, 5000), since = 20).isEmpty)
    }

    /** Whether what trips did lately is still open or all is final, as after a restart. */
    @Test
    fun aSwapOnARandomDayLastsThroughALaterLook() {
        for (since in listOf(20, 1000)) {
            val changed = (1..5000).filter { seed ->
                val random = Random(seed)
                val before = List(random.nextInt(1, 5)) { i ->
                    pin(i + 1L, i + 1, places.random(random)).let { if (random.nextInt(4) > 0) it.of(i + 1L) else it }
                }
                val trips = List(random.nextInt(1, 5)) { i -> trip(30 * i + 30, 30 * i + 45, places.random(random), places.random(random)) }.toTypedArray()
                val stored = before.after(changes(before, *trips, since = since))
                val tapped = stored.filter { it.removal == null }.random(random)
                val option = swapOptions(stored, emptyList(), tapped).random(random)
                val swap = swapVehicle(stored, tapped, option, rules, nowMillis = 200 * 60_000L).associateBy { it.id }
                val swapped = stored.map { swap[it.id] ?: it }
                val changes = changes(swapped, *trips, since = since)
                // One that isn't the user's can still give way to what arrived beside it.
                val isJustGone = option == SwapOption.NotMine && changes.removed.keys == setOf(tapped.id) && changes.restored.isEmpty()
                changes(stored, *trips, since = since).isEmpty && !changes.isEmpty && !isJustGone
            }
            assertEquals("open since $since", emptyList<Int>(), changed)
        }
    }

    @Test
    fun whereTheUserPutsACarOnARandomDayItStandsAlsoAfterALaterLook() {
        for (since in listOf(20, 1000)) {
            val wrong = (1..5000).filter { seed ->
                val random = Random(seed)
                val before = List(random.nextInt(1, 5)) { i -> pin(i + 1L, i + 1, places.random(random)).of(i + 1L) }
                val trips = List(random.nextInt(1, 5)) { i -> trip(30 * i + 30, 30 * i + 45, places.random(random), places.random(random)) }.toTypedArray()
                val stored = before.after(changes(before, *trips, since = since))
                val car = checkNotNull(before.random(random).vehicle)
                val pin = stored.random(random)
                val at = if (random.nextBoolean()) StandsAt(pin.timeMillis, pin.standsAt, pin, isFound = true) else StandsAt(NOW, place(places.random(random)))
                val placed = placeVehicle(stored, car, at, rules.nearMeters, NOW)
                val said = stored.filter { old -> placed.none { it.id == old.id } } + placed.map { if (it.id == 0L) it.copy(id = 99) else it }
                val later = said.after(changes(said, *trips, since = since))
                val parked = later.filter { it.vehicle?.id == car.id && it.removal == null }.map { it.standsAt }
                // Two pins just as far from a trip can swap places at a next look, whatever the user says.
                changes(stored, *trips, since = since).isEmpty &&
                    (parked != listOf(at.place) || lastPinOf(later, car.id)?.standsAt != at.place)
            }
            assertEquals("open since $since", emptyList<Int>(), wrong)
        }
    }

    /** The car was said to be where it was all along; the end of the bus trip that it was thought to have made is now found further on. */
    @Test
    fun aTripSaidToBeAnothersLeavesNoPinOfMyCarWhenItsEndShifts() {
        val pins = listOf(pin(1, 5, 0, removed = 10, by = PinRemoval.By.TRIP).of(7), pin(2, 20, 5000).of(7))
        val placed = placeVehicle(pins, checkNotNull(pins[0].vehicle), StandsAt(NOW, place(3000)), rules.nearMeters, NOW)
            .map { if (it.id == 0L) it.copy(id = 3) else it }

        val changes = changes(placed, trip(10, 21, 0, 5150), since = 5)

        assertEquals(emptyList<Long>(), changes.added.mapNotNull { it.vehicleId })
        assertEquals(emptySet<Long>(), changes.removed.keys + changes.restored)
    }

    @Test
    fun aTripFromWhereTheUserPutMyCarIsMyCarsAlsoWhenItStoodElsewhereLater() {
        val pins = listOf(setByHand(1, 10, 0, vehicle = 7, said = 100), pin(2, 70, 5000, removed = 90, by = PinRemoval.By.TRIP).of(7))

        assertEquals(listOf<Long?>(7), changes(pins, trip(120, 130, 0, 9000), since = 100).added.map { it.vehicleId })
    }

    /** What the user named or took away in between makes no difference. */
    @Test
    fun aSwapOnARandomDayGivesBackWhatTheTripToThatPinTook() {
        val wrong = (1..5000).mapNotNull { seed ->
            val random = Random(seed)
            val before = List(random.nextInt(1, 4)) { i ->
                pin(i + 1L, i + 1, places.random(random)).let { if (random.nextBoolean()) it.of(i + 1L) else it }
            }
            val trips = List(random.nextInt(1, 5)) { i -> trip(30 * i + 30, 30 * i + 45, places.random(random), places.random(random)) }
            val trip = trips.last()
            val day = before.after(changes(before, *trips.toTypedArray()))
            val stored = day.map { if (it.id > before.size) it.saidSomethingAbout(random, trip) else it }
            val tapped = stored.first { it.timeMillis == trip.endMillis }
            val back = swapVehicle(stored, tapped, SwapOption.New, rules, nowMillis = 200 * 60_000L)
                .filter { it.removal == null && it.id != tapped.id }.map { it.id }
            val taken = stored.goneAt(trip.startMillis)
            val isRight = if (tapped.vehicle == null) {
                back.isEmpty()
            } else if (taken.isEmpty()) {
                back.size <= 1 && stored.goneAt(trip.endMillis).containsAll(back)
            } else {
                back == taken
            }
            "$seed: $back of $taken".takeIf { !isRight || stored.parksTwice(tapped) }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    /** Whether saying that [tapped] is of a vehicle that stands nowhere makes any vehicle stand at two places. */
    private fun List<ParkPin>.parksTwice(tapped: ParkPin): Boolean = mapNotNull { it.vehicle }.distinct().let { vehicles ->
        swapOptions(this, vehicles, tapped).filterIsInstance<SwapOption.Own>().any { option ->
            val swap = swapVehicle(this, tapped, option, rules, nowMillis = 200 * 60_000L).associateBy { it.id }
            val parked = map { swap[it.id] ?: it }.filter { it.removal == null }.mapNotNull { it.vehicle?.id }
            parked.count { it == option.vehicle.id } != 1
        }
    }

    private fun ParkPin.saidSomethingAbout(random: Random, last: Trip): ParkPin = when (random.nextInt(4)) {
        0 -> if (vehicle == null) of(20) else this
        1 -> if (removal == null && timeMillis < last.endMillis) copy(removal = PinRemoval(last.endMillis + 1, PinRemoval.By.USER)) else this
        else -> this
    }

    private fun List<ParkPin>.goneAt(millis: Long) = filter { it.removal?.atMillis == millis }.map { it.id }

    private companion object {
        const val NOW = 200 * 60_000L
    }

    private val places = listOf(0, 60, 300, 5000, 5070, 9000)

    private fun List<ParkPin>.after(changes: PinChanges): List<ParkPin> = map { pin ->
        val vehicle = changes.vehicles[pin.id]?.let { Vehicle(it, pin.transport, 0) } ?: pin.vehicle
        val removal = changes.removed[pin.id]?.let { PinRemoval(it, PinRemoval.By.TRIP) } ?: pin.removal.takeIf { pin.id !in changes.restored }
        pin.copy(vehicle = vehicle, removal = removal)
    } + changes.added.mapIndexed { i, new ->
        val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
        val vehicle = new.vehicleId?.let { Vehicle(it, new.transport, 0) }
        ParkPin(size + 1L + i, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, 0, removal, vehicle)
    }

    @Test
    fun anotherCarWithoutANameLeavesTheVehicleWhereItArrivesAlone() {
        val pins = listOf(pin(1, 3, 5050).of(7), pin(2, 6, 0))

        val changes = changes(pins, trip(10, 20, 0, 5000))

        assertEquals(setOf(2L), changes.removed.keys)
        assertEquals(listOf<Long?>(null), changes.added.map { it.vehicleId })
    }

    @Test
    fun aTripTheUserSaidTookAnotherPinLeavesTheRightOneAlone() {
        val volvo = pin(1, 10, 0).of(1).copy(keptMillis = 100 * 60_000L)
        val fiat = pin(2, 20, 30, removed = 100, by = PinRemoval.By.CORRECTION).of(2)
        val trip = trip(101, 130, 0, 9000)

        val done = changes(listOf(volvo, fiat), trip, since = 90).added.single()
        assertEquals("the new pin is that of the one that drove", 2L, done.vehicleId)
        assertTrue("and nothing changes at a next look", changes(listOf(volvo, fiat, pin(3, 130, 9000).of(2)), trip, since = 90).isEmpty)
    }

    @Test
    fun aTripTheUserSaidTookNoneOfThePinsTakesNoOther() {
        val volvo = pin(1, 10, 0).of(1).copy(keptMillis = 100 * 60_000L)
        val nearby = pin(2, 20, 30).of(2)
        val pins = listOf(volvo, nearby, pin(3, 130, 9000).of(3))

        assertTrue(changes(pins, trip(101, 130, 0, 9000), since = 90).isEmpty)
        assertEquals("a later trip takes it as ever", setOf(1L), changes(pins, trip(101, 130, 0, 9000), trip(200, 230, 0, 9000), since = 90).removed.keys)
    }

    private fun setByHand(id: Long, minute: Int, north: Int, vehicle: Long, said: Int = minute) =
        pin(id, minute, north).of(vehicle).copy(isSet = true, saidMillis = said * 60_000L)

    @Test
    fun aGuessALittleCloserThanMyCarLeavesItsTripToMyCar() {
        val pins = listOf(pin(1, 5, 150).of(7), pin(2, 6, 60))

        assertEquals(setOf(1L), changes(pins, trip(10, 20, 0, 5000)).removed.keys)
    }

    @Test
    fun aGuessMuchCloserThanMyCarKeepsItWhereItIs() {
        val pins = listOf(pin(1, 5, 200).of(7), pin(2, 6, 20))

        val changes = changes(pins, trip(10, 20, 0, 5000))

        assertEquals(setOf(2L), changes.removed.keys)
        assertEquals(listOf<Long?>(null), changes.added.map { it.vehicleId })
    }

    @Test
    fun aTripThatTookNothingIsWithNoneOfMyVehiclesAlsoWhereItEndsBesideOne() {
        val pins = listOf(pin(1, 3, 5050).of(7))

        val changes = changes(pins, trip(10, 20, 0, 5000))

        assertEquals(emptySet<Long>(), changes.removed.keys)
        assertEquals(listOf<Long?>(null), changes.added.map { it.vehicleId })
    }

    @Test
    fun aTripFromAnOldPlaceOfACarThatStandsElsewhereLeavesItAlone() {
        val pins = listOf(pin(1, 3, 0).of(7), pin(2, 6, 9000).of(7))

        val changes = changes(pins, trip(10, 20, 0, 5000))

        assertEquals(emptySet<Long>(), changes.removed.keys)
        assertEquals(listOf<Long?>(null), changes.added.map { it.vehicleId })
    }

    @Test
    fun aRecentPinSetByHandStaysWithoutATripAndTheNextTripTakesIt() {
        val byHand = setByHand(1, 15, 0, vehicle = 7)

        assertTrue(changes(listOf(byHand), since = 10).isEmpty)
        val changes = changes(listOf(byHand), trip(30, 40, 50, 5000), since = 10)
        assertEquals(setOf(1L), changes.removed.keys)
        assertEquals(listOf<Long?>(7), changes.added.map { it.vehicleId })
    }

    @Test
    fun aPinSetByHandWhereATripHasJustEndedIsThePinOfThatTrip() {
        assertTrue(changes(listOf(setByHand(1, 21, 5030, vehicle = 7)), trip(10, 20, 0, 5000), since = 5).isEmpty)
    }

    @Test
    fun aTripInAnotherCarStillLeavesThatWhereOneWasSetByHand() {
        val pins = listOf(pin(1, 4, 0).of(8), setByHand(2, 21, 5030, vehicle = 7))

        val changes = changes(pins, trip(10, 20, 0, 5000), since = 5)

        assertEquals(setOf(1L), changes.removed.keys)
        assertEquals(listOf<Long?>(8), changes.added.map { it.vehicleId })
    }

    /** The bus had taken the car's pin; on the way the user said that the car stands somewhere. */
    @Test
    fun aTripDuringWhichTheUserSaidWhereTheCarStandsWasWithSomethingElse() {
        val taken = pin(1, 5, 0, removed = 10, by = PinRemoval.By.CORRECTION).of(7)
        val said = setByHand(2, 15, 3000, vehicle = 7).copy(keptMillis = 10 * 60_000L)

        val changes = changes(listOf(taken, said), trip(10, 40, 0, 9000), since = 5)

        assertEquals(emptySet<Long>(), changes.removed.keys)
        assertEquals(listOf<Long?>(null), changes.added.map { it.vehicleId })
    }

    @Test
    fun aPinSetByHandThatATripTookComesBackWhenThereIsNoSuchTrip() {
        val taken = setByHand(1, 15, 0, vehicle = 7).copy(removal = PinRemoval(30 * 60_000L, PinRemoval.By.TRIP))

        assertEquals(setOf(1L), changes(listOf(taken), since = 10).restored)
    }
}
