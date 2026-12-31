package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.PinRemoval.By.TRIP
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.testing.TestKind
import com.bagelorb.dudepark.core.testing.testParkPinRules
import java.time.Duration
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/** The user puts every wrong trip of made-up days with two cars and bus rides right, in any order; places are metres north. */
@Category(TestKind.Logic::class)
class CorrectedTripsTest {
    private val volvo = Vehicle(1, Transport.VEHICLE, 0, "Volvo")
    private val fiat = Vehicle(2, Transport.VEHICLE, 0, "Fiat")

    /** Where both cars really went, among bus rides, and the [pins] that the app made of it. */
    private inner class Days(seed: Int) {
        private val random = Random(seed)
        private var ids = 100L
        private var now = 90_000L
        private val where = mutableMapOf(volvo to 0, fiat to listOf(0, 5000).random(random))
        private var pins = where.map { (car, north) -> pin(car.id, 10 * car.id, north, car).copy(isSet = true) }
        private val truth = mutableListOf<Vehicle?>()
        private val trips = buildList {
            var at = 0
            repeat(random.nextInt(1, 6)) { count ->
                val to = (listOf(0, 5000, 9000, 14_000) - at).random(random)
                val driven = (where.filterValues { it == at }.keys + null).random(random)
                if (driven != null) where[driven] = to
                truth += driven
                val start = 1000L * (count + 1)
                add(Trip(Transport.VEHICLE, listOf(place(at)), minutes(start), place(to), minutes(start + 30), ended = true))
                at = to
            }
        }

        private fun minutes(count: Long) = Duration.ofMinutes(count).toMillis()

        private fun place(north: Int) = Place(52.0 + north / 111_195.0, 5.0)

        private fun pin(id: Long, time: Long, north: Int, vehicle: Vehicle) =
            ParkPin(id, minutes(time), place(north).latitude, 5.0, Transport.VEHICLE, 0, vehicle = vehicle)

        private fun look(count: Int, since: Long = 30, reopened: Long? = null) = look(trips.take(count), since, reopened)

        private fun look(trips: List<Trip>, since: Long, reopened: Long?) =
            pinChanges(pins, trips, testParkPinRules, OpenPeriod(minutes(30), minutes(since), reopened?.let(::minutes)))

        private fun store(changes: PinChanges) {
            val cars = where.keys.associateBy { it.id }
            pins = pins.map { pin ->
                val linked = pin.copy(vehicle = changes.vehicles[pin.id]?.let(cars::get) ?: pin.vehicle)
                when (pin.id) {
                    in changes.removed -> linked.copy(removal = PinRemoval(changes.removed.getValue(pin.id), TRIP))
                    in changes.restored -> linked.copy(removal = null)
                    else -> linked
                }
            } + changes.added.map { new ->
                val vehicle = cars[new.vehicleId] ?: Vehicle(ids++, Transport.VEHICLE, 0, isTracked = false)
                pin(ids++, 0, 0, vehicle).copy(
                    timeMillis = new.timeMillis, latitude = new.place.latitude, removal = new.takenMillis?.let { PinRemoval(it, TRIP) },
                )
            }
        }

        private fun assign(trip: Trip, vehicle: Vehicle?) {
            val fresh = ids++
            val changed = assignTrip(pins, trip, vehicle, testParkPinRules, minutes(now++))
                .map { pin -> if (pin.vehicle?.id == -1L) pin.copy(vehicle = pin.vehicle?.copy(id = fresh)) else pin }
            assertEquals("each pin once", changed.size, changed.distinctBy { it.id }.size)
            pins = pins.map { pin -> changed.firstOrNull { it.id == pin.id } ?: pin } +
                changed.filter { it.id == 0L }.map { it.copy(id = ids++) }
        }

        private fun vehicleOf(trip: Trip) = pinOfTrip(pins, trip, testParkPinRules)?.trackedVehicle

        /** Whether there was something wrong to put right. */
        fun check(name: String): Boolean {
            if (!drive()) return false
            val wrong = trips.indices.shuffled(random).filter { vehicleOf(trips[it]) != truth[it] }
            // The user can be mistaken at first too.
            wrong.filter { random.nextInt(4) == 0 }.forEach { assign(trips[it], listOf(volvo, fiat, null).random(random)) }
            trips.indices.shuffled(random).forEach { assign(trips[it], truth[it]) }

            assertEquals(name, truth, trips.map(::vehicleOf))
            if (wrong.isEmpty()) return false
            assertRight(name)
            listOf(30L, 1500L, 90_000L).forEach { assertTrue("$name: the keeper changes it since $it", look(trips.size, it).isEmpty) }
            assertRightAfterAMerge(name)
            return true
        }

        /**
         * Whether the pins that the app makes of the trips are a start: between two cars side by side it can take one for a trip and later
         * the other, which isn't the user's doing.
         */
        private fun drive(): Boolean {
            trips.indices.forEach { store(look(it + 1)) }
            return !isMixedUp()
        }

        private fun isMixedUp() =
            pins.any { pin -> pin.trackedVehicle != null && pin.stood && pin.removal?.let { endOf(it)?.vehicle != pin.vehicle } == true }

        /** The user merges a trip that was with neither car into another class, while correcting the others. Whether both could be done. */
        fun checkMergedAway(name: String): Boolean {
            val gone = trips.indices.filter { truth[it] == null }.randomOrNull(random)
            if (gone == null || !drive()) return false
            val others = trips.indices.minus(gone).shuffled(random)
            val before = random.nextInt(others.size + 1)
            others.take(before).forEach { assign(trips[it], truth[it]) }
            // They may have said something of this one too, right or wrong.
            if (random.nextBoolean()) assign(trips[gone], listOf(volvo, fiat, null).random(random))
            val from = trips[gone].startMillis / 60_000 - 10

            store(look(trips - trips[gone], from, reopened = from))
            if (pins.none { it.tripSaidMillis != null } && isMixedUp()) return false
            others.drop(before).forEach { assign(trips[it], truth[it]) }
            if (pins.none { it.tripSaidMillis != null }) return false
            assertStanding("$name merged")
            store(look(trips, from, reopened = from))
            where.keys.forEach { assertEquals("$name undone: $it", 1, standing(it).size) }
            assign(trips[gone], null)
            assertRight("$name undone and corrected")
            return true
        }

        private fun assertRight(name: String) {
            assertEquals(name, truth, trips.map(::vehicleOf))
            assertStanding(name)
        }

        private fun assertStanding(name: String) =
            assertEquals(name, where.mapValues { listOf(it.value) }, where.keys.associateWith(::standing))

        private fun assertRightAfterAMerge(name: String) {
            val corrected = pins
            trips.map { it.startMillis / 60_000 - 10 }.forEach { from ->
                store(look(trips.size, from, reopened = from))
                assertRight("$name after a merge from $from on")
                pins = corrected
            }
        }

        /** The pin at the end of the trip that took one. */
        private fun endOf(removal: PinRemoval) = pins.filter { it.timeMillis >= removal.atMillis }.minByOrNull { it.timeMillis }

        /** Where [car] stands now. */
        private fun standing(car: Vehicle) = pins.filter { it.vehicle?.id == car.id && it.removal == null }.map(::north)

        private fun north(pin: ParkPin) = ((pin.latitude - 52) * 111_195).roundToInt()
    }

    @Test
    fun everyCarIsWhereItReallyIsAndTheKeeperLeavesItThere() {
        val checked = (0 until RUNS).count { seed -> Days(seed).check("seed $seed") }
        assertTrue("$checked", checked > RUNS / 2)
    }

    @Test
    fun aTripMergedAwayAfterCorrectingTheOthersLeavesEveryCarWhereItReallyIs() {
        val checked = (0 until RUNS).count { seed -> Days(seed).checkMergedAway("seed $seed") }
        assertTrue("$checked", checked > RUNS / 3)
    }

    private companion object {
        const val RUNS = 60_000
    }
}
