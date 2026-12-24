package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test

/** What trips do to the pins. Times are minutes; places are metres north of one point. */
class PinChangesTest {
    private val rules = ParkPinRules(
        minTripMeters = 300.0, nearMeters = 100.0, minStop = Duration.ofMinutes(5),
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

    private fun added(minute: Int, north: Int, transport: Transport = Transport.VEHICLE) = NewPin(transport, minute * 60_000L, place(north))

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
    fun aPinJustOutsideTheDistanceStays() {
        assertEquals(emptyMap<Long, Long>(), changes(listOf(pin(1, 5, 130)), trip(10, 20, 0, 5000, ended = false)).removed)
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

        assertEquals(PinChanges(mapOf(1L to 10 * 60_000L), emptySet(), listOf(added(70, 10))), changes)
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
}
