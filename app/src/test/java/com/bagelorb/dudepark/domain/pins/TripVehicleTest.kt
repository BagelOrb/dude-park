package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.PinRemoval.By.CORRECTION
import com.bagelorb.dudepark.core.model.PinRemoval.By.TRIP
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** Whose place changes when the user says which vehicle a trip was with; times are minutes, places metres north. */
@Category(TestKind.Logic::class)
class TripVehicleTest {
    private val volvo = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
    private val fiat = Vehicle(2, Transport.VEHICLE, 0, "Fiat")
    private val guess = Vehicle(3, Transport.VEHICLE, 0, isTracked = false)

    private fun minutes(count: Long) = Duration.ofMinutes(count).toMillis()

    private fun place(north: Int) = Place(52.0 + north / 111_195.0, 5.0)

    private fun pin(id: Long, time: Long, north: Int, vehicle: Vehicle?, taken: Long? = null, by: PinRemoval.By = TRIP) = ParkPin(
        id, minutes(time), place(north).latitude, 5.0, Transport.VEHICLE, 0, taken?.let { PinRemoval(minutes(it), by) }, vehicle,
    )

    private fun trip(start: Long, end: Long, from: Int, to: Int, ended: Boolean = true) =
        Trip(Transport.VEHICLE, listOf(place(from)), minutes(start), place(to), minutes(end), ended)

    private fun List<ParkPin>.assign(trip: Trip, vehicle: Vehicle?, now: Long = 1000): List<ParkPin> {
        val changed = assignTrip(this, trip, vehicle, testParkPinRules, minutes(now))
        return map { old -> changed.firstOrNull { it.id == old.id } ?: old } + changed.filter { it.id == 0L }
    }

    private fun List<ParkPin>.standing() = filter { it.removal == null }.associate { it.vehicle?.name to it.id }

    @Test
    fun theLastTripMovesTheRightVehicleAndGivesTheWrongOneBack() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 5000, fiat), pin(3, 70, 9000, volvo))

        val after = pins.assign(trip(50, 70, 0, 9000), fiat)

        assertEquals(mapOf("Volvo" to 1L, "Fiat" to 3L), after.standing())
        assertEquals(PinRemoval(minutes(50), CORRECTION), after[1].removal)
        assertEquals(3L, lastPinOf(after, fiat.id)?.id)
        assertEquals(1L, lastPinOf(after, volvo.id)?.id)
    }

    @Test
    fun sayingItWasTheFirstOneAfterAllPutsBothBack() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 5000, fiat), pin(3, 70, 9000, volvo))
        val trip = trip(50, 70, 0, 9000)

        val after = pins.assign(trip, fiat).assign(trip, volvo, now = 1100)

        assertEquals("Volvo", after[2].vehicle?.name)
        assertEquals(3L, lastPinOf(after, volvo.id)?.id)
        assertEquals(mapOf("Volvo" to 3L, "Fiat" to 2L), after.standing())
    }

    @Test
    fun anOldTripChangesNothingThatIsParkedNow() {
        val pins = listOf(
            pin(1, 10, 0, volvo, taken = 50), pin(2, 70, 9000, volvo, taken = 100), pin(3, 120, 20_000, volvo), pin(4, 200, -5000, fiat),
        )

        val after = pins.assign(trip(50, 70, 0, 9000), fiat)

        assertEquals(fiat, after[1].vehicle)
        assertEquals("who took it was the Volvo's, and the Fiat was seen elsewhere later", PinRemoval(minutes(200) - 1, CORRECTION), after[1].removal)
        assertEquals("it was at the first place until it was seen elsewhere", PinRemoval(minutes(120) - 1, CORRECTION), after[0].removal)
        assertEquals(pins.drop(2), after.drop(2))
        assertEquals(4L, lastPinOf(after, fiat.id)?.id)
    }

    @Test
    fun aGuessBecomesWhereTheVehicleStands() {
        val pins = listOf(pin(1, 10, 0, volvo), pin(2, 70, 9000, guess))

        val after = pins.assign(trip(50, 70, 0, 9000), volvo)

        assertEquals(mapOf("Volvo" to 2L), after.standing())
    }

    @Test
    fun aTripWithoutAPinGetsOneThatStandsOnlyWhenNothingCameLater() {
        val trip = trip(50, 70, 0, 9000)

        val last = listOf(pin(1, 10, 0, volvo)).assign(trip, volvo)
        val older = listOf(pin(1, 10, 0, volvo, taken = 100), pin(2, 120, 5000, volvo)).assign(trip, volvo)

        assertEquals(mapOf("Volvo" to 0L), last.standing())
        assertEquals(minutes(70), last.last().timeMillis)
        assertEquals(mapOf("Volvo" to 2L), older.standing())
        assertEquals(PinRemoval(minutes(120) - 1, CORRECTION), older.last().removal)
    }

    @Test
    fun withNoVehicleThePinIsAGuessAndTheVehicleIsBack() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(3, 70, 9000, volvo))

        val after = pins.assign(trip(50, 70, 0, 9000), null)

        assertEquals(Vehicle(-1, Transport.VEHICLE, minutes(1000), isTracked = false), after[1].vehicle)
        assertEquals(1L, lastPinOf(after, volvo.id)?.id)
        assertNull(after[0].removal)
    }

    @Test
    fun whereTheUserSawItSinceTheTripStays() {
        val seen = pin(1, 10, 0, volvo).copy(saidMillis = minutes(90))

        val after = listOf(seen, pin(2, 70, 9000, guess)).assign(trip(50, 70, 0, 9000), volvo)

        assertEquals(mapOf("Volvo" to 1L), after.standing())
    }

    @Test
    fun nothingChangesForTheSameVehicleOrATripThatGoesOn() {
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(3, 70, 9000, volvo))

        assertEquals(pins, pins.assign(trip(50, 70, 0, 9000), volvo))
        assertEquals(pins, pins.assign(trip(50, 70, 0, 9000, ended = false), fiat))
        assertEquals(emptyList<ParkPin>(), emptyList<ParkPin>().assign(trip(50, 70, 0, 9000), null))
        assertEquals("of another kind", pins, pins.assign(trip(50, 70, 0, 9000), fiat.copy(transport = Transport.BICYCLE)))
    }

    /** The keeper looks at the same trips again and must leave what the user said. */
    @Test
    fun aNextLookOfTheKeeperChangesNothing() {
        val trip = trip(50, 70, 0, 9000)
        val open = OpenPeriod(tripsAfterMillis = minutes(5), decisionsSinceMillis = minutes(5))
        val pins = listOf(pin(1, 10, 0, volvo, taken = 50), pin(2, 20, 5000, fiat), pin(3, 70, 9000, volvo))
        val first = trip(1, 10, -9000, 0)

        listOf(fiat, null).forEach { vehicle ->
            val after = pins.assign(trip, vehicle).map { it.copy(isSet = it.isSet || it.id == 2L) }
            val changes = pinChanges(after, listOf(first, trip), testParkPinRules, open)
            assertEquals("$vehicle: $changes", true, changes.isEmpty)
        }
    }

    private val out = trip(480, 510, 0, 9000)
    private val back = trip(1020, 1050, 9000, 0)

    /** Two bus rides that the app thought were with the Volvo. */
    private val byBus = listOf(pin(1, 10, 0, volvo, taken = 480), pin(2, 510, 9000, volvo, taken = 1020), pin(3, 1050, 0, volvo))

    /** With both trips in the open period, and before it; the trip to the first pin is from before both. */
    private fun List<ParkPin>.nextLooks() = listOf(15L, 2000L).map { since ->
        pinChanges(this, listOf(out, back), testParkPinRules, OpenPeriod(tripsAfterMillis = minutes(5), decisionsSinceMillis = minutes(since)))
    }

    @Test
    fun aNextLookLeavesAnOlderTripUnassigned() {
        val after = byBus.assign(out, null, now = 2000)

        assertEquals(mapOf("Volvo" to 3L), after.standing())
        after.nextLooks().forEach { assertTrue("$it", it.isEmpty) }
    }

    @Test
    fun twoTripsUnassignedInAnyOrderLeaveTheVehicleWhereItWas() {
        listOf(listOf(out, back), listOf(back, out)).forEach { order ->
            val after = byBus.assign(order[0], null, now = 2000).assign(order[1], null, now = 2010)

            assertEquals(mapOf("Volvo" to 1L, null to 3L), after.standing())
            after.nextLooks().forEach { assertTrue("$it", it.isEmpty) }
        }
    }

    @Test
    fun givingAnOlderTripBackIsAsBefore() {
        val after = byBus.assign(out, null, now = 2000).assign(out, volvo, now = 2010)

        assertEquals(byBus.map { it.removal?.atMillis }, after.map { it.removal?.atMillis })
        assertEquals(byBus.map { it.vehicle }, after.map { it.vehicle })
    }

    @Test
    fun aPlaceThatWasLeftForALaterOneOfTheWrongVehicleIsNotLeft() {
        val trip = trip(50, 70, 0, 9000)
        val missed = listOf(pin(1, 10, 0, volvo, taken = 100), pin(2, 120, 5000, volvo)).assign(trip, volvo).map { if (it.id == 0L) it.copy(id = 3) else it }

        assertEquals(mapOf("Volvo" to 2L, "Fiat" to 3L), missed.assign(trip, fiat, now = 1100).standing())
    }
}
