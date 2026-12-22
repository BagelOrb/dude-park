package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test

/** What trips do to the pins. Times are minutes; places are metres north of one point. */
class PinChangesTest {
    private val rules = ParkPinRules(
        minTripMeters = 300.0, nearMeters = 100.0, minStop = Duration.ofMinutes(5),
        maxGap = Duration.ofMinutes(5), maxBridgeGap = Duration.ofMinutes(30),
    )

    private fun place(north: Int) = Place(52.0 + north / 111_195.0, 5.0)

    private fun trip(from: Int, to: Int, start: Int?, end: Int, transport: Transport = Transport.VEHICLE, ended: Boolean = true) =
        Trip(transport, start?.let(::place), from * 60_000L, place(end), to * 60_000L, ended)

    private fun pin(id: Long, minute: Int, north: Int, transport: Transport = Transport.VEHICLE, removed: Int? = null) =
        ParkPin(id, minute * 60_000L, place(north).latitude, place(north).longitude, transport, 0, removed?.let { it * 60_000L })

    private fun changes(pins: List<ParkPin>, vararg trips: Trip) = pinChanges(pins, trips.toList(), rules)

    private fun added(minute: Int, north: Int, transport: Transport = Transport.VEHICLE) = NewPin(transport, minute * 60_000L, place(north))

    @Test
    fun anEndedTripLeavesAPinAtItsEnd() {
        assertEquals(PinChanges(emptySet(), listOf(added(20, 5000))), changes(emptyList(), trip(10, 20, 0, 5000)))
    }

    @Test
    fun aTripThatGoesOnLeavesNoPin() {
        assertEquals(PinChanges(emptySet(), emptyList()), changes(emptyList(), trip(10, 20, 0, 5000, ended = false)))
    }

    @Test
    fun aTripStartingNearAPinRemovesItWhileStillGoing() {
        val pins = listOf(pin(1, 5, 60), pin(2, 6, 3000))

        assertEquals(PinChanges(setOf(1L), emptyList()), changes(pins, trip(10, 20, 0, 5000, ended = false)))
    }

    @Test
    fun aPinJustOutsideTheDistanceStays() {
        assertEquals(emptySet<Long>(), changes(listOf(pin(1, 5, 130)), trip(10, 20, 0, 5000, ended = false)).removed)
    }

    @Test
    fun aRideLeavesTheCarsPinAlone() {
        val changes = changes(listOf(pin(1, 5, 0)), trip(10, 20, 0, 5000, Transport.BICYCLE))

        assertEquals(PinChanges(emptySet(), listOf(added(20, 5000, Transport.BICYCLE))), changes)
    }

    @Test
    fun anUnknownStartRemovesNothing() {
        assertEquals(emptySet<Long>(), changes(listOf(pin(1, 5, 0)), trip(10, 20, null, 5000)).removed)
    }

    @Test
    fun lookingAtTheSameTripAgainChangesNothing() {
        assertEquals(PinChanges(emptySet(), emptyList()), changes(listOf(pin(1, 21, 5010)), trip(10, 20, 0, 5000)))
    }

    @Test
    fun aRemovedPinDoesNotComeBack() {
        assertEquals(PinChanges(emptySet(), emptyList()), changes(listOf(pin(1, 20, 5000, removed = 25)), trip(10, 20, 0, 5000)))
    }

    @Test
    fun thereAndBackLeavesOnePinAtHome() {
        val changes = changes(listOf(pin(1, 5, 0)), trip(10, 20, 0, 5000), trip(60, 70, 5020, 10))

        assertEquals(PinChanges(setOf(1L), listOf(added(70, 10))), changes)
    }

    @Test
    fun aPinInsideATripThatWentOnIsRemoved() {
        val changes = changes(listOf(pin(1, 20, 5000)), trip(10, 40, 0, 9000))

        assertEquals(PinChanges(setOf(1L), listOf(added(40, 9000))), changes)
    }

    @Test
    fun aNewPinReplacesOneAtTheSamePlace() {
        val changes = changes(listOf(pin(1, 5, 5050)), trip(100, 120, 0, 5000))

        assertEquals(PinChanges(setOf(1L), listOf(added(120, 5000))), changes)
    }
}
