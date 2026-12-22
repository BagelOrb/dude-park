package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport

data class NewPin(val transport: Transport, val timeMillis: Long, val place: Place)

/** The stored pins that go, by id with the time of the trip that takes them; those whose removal is taken back; and the new ones. */
data class PinChanges(val removed: Map<Long, Long>, val restored: Set<Long>, val added: List<NewPin>) {
    val isEmpty: Boolean get() = removed.isEmpty() && restored.isEmpty() && added.isEmpty()
}

/**
 * How far earlier looks are final. The class of a ride can still turn as its log grows, so what trips did lately is decided anew at
 * each look.
 */
data class OpenPeriod(
    /** Only trips that end after this still do something. */
    val tripsAfterMillis: Long,
    /** A removal by a trip from here on, and a pin set from here on, stand only as long as the track has the trip. */
    val decisionsSinceMillis: Long,
)

/**
 * What the [trips] (all of the log at hand, oldest first) change about the stored [pins], the removed ones among them. The same trips
 * give no more changes once these are stored.
 */
fun pinChanges(pins: List<ParkPin>, trips: List<Trip>, rules: ParkPinRules, open: OpenPeriod): PinChanges {
    val perTransport = Transport.entries.map { transport ->
        TransportPins(pins.filter { it.transport == transport }, trips.filter { it.transport == transport }, rules, open).changes(transport)
    }
    return PinChanges(
        removed = perTransport.fold(emptyMap()) { all, one -> all + one.removed },
        restored = perTransport.flatMap { it.restored }.toSet(),
        added = perTransport.flatMap { it.added },
    )
}

/** The pins of one transport, and what its trips make of them. */
private class TransportPins(
    stored: List<ParkPin>,
    private val trips: List<Trip>,
    private val rules: ParkPinRules,
    private val open: OpenPeriod,
) {
    /** A pin, stored ([pin]) or new. */
    private class Spot(val timeMillis: Long, val place: Place, val pin: ParkPin? = null)

    private val spots = stored.map { Spot(it.timeMillis, Place(it.latitude, it.longitude), it) }

    /** Gone for good: no trip brings these back, or sets another in their place. */
    private val gone = spots.filter { spot ->
        spot.pin?.removal?.let { it.by == PinRemoval.By.USER || it.atMillis < open.decisionsSinceMillis } == true
    }
    private val candidates = spots - gone.toSet()

    private val doneTrips = trips.filter { it.endMillis <= open.tripsAfterMillis }

    /** The pins that are there, up to the trip looked at. */
    private val here = candidates.filterTo(mutableListOf()) { it.timeMillis < open.decisionsSinceMillis || stands(it) }
    private val takenAt = mutableMapOf<Spot, Long>()

    fun changes(transport: Transport): PinChanges {
        trips.filter { it.endMillis > open.tripsAfterMillis }.forEach(::follow)
        return PinChanges(
            removed = candidates.filter { it.pin?.removal == null && it !in here }
                .associate { checkNotNull(it.pin).id to (takenAt[it] ?: it.timeMillis) },
            restored = here.mapNotNull { it.pin }.filter { it.removal != null }.map { it.id }.toSet(),
            added = here.filter { it.pin == null }.map { NewPin(transport, it.timeMillis, it.place) },
        )
    }

    private fun follow(trip: Trip) {
        val own = here.firstOrNull { it.pin == null && isLeftBy(it, trip) } ?: ownOf(trip, ::isLeftBy)
        take(trip.endMillis) { it != own && isLeftBy(it, trip) } // the end of a trip can shift a little between looks
        // Set where tracking was stopped, on the way.
        take(trip.endMillis) { it != own && it.timeMillis > trip.startMillis && it.timeMillis < trip.endMillis }
        trip.start?.let { start -> take(trip.startMillis) { it.timeMillis <= trip.startMillis && isNear(it, start) } }
        if (!trip.ended || gone.any { isLeftBy(it, trip) }) return
        take(trip.endMillis) { it != own && it.timeMillis <= trip.endMillis && isNear(it, trip.end) }
        if (own == null) {
            here += Spot(trip.endMillis, trip.end)
        } else if (own !in here) {
            here += own
        }
    }

    private fun take(atMillis: Long, taken: (Spot) -> Boolean) {
        here.filter(taken).forEach {
            here -= it
            takenAt[it] = atMillis
        }
    }

    /**
     * Whether a recent pin has its trip: one that is done, or, while the pin is there, one that may still go on. For a trip that is done
     * its time is enough, as no other pin will come.
     */
    private fun stands(spot: Spot): Boolean = if (spot.pin?.removal == null) {
        doneTrips.any { isAtEndOf(spot, it) } || trips.any { isLeftBy(spot, it) }
    } else {
        doneTrips.any { trip -> isAtEndOf(spot, trip) && gone.none { isAtEndOf(it, trip) } && ownOf(trip, ::isAtEndOf) == spot }
    }

    /** The one pin of [trip] among those that match it: rather one that is there. */
    private fun ownOf(trip: Trip, matches: (Spot, Trip) -> Boolean): Spot? = candidates.filter { matches(it, trip) }
        .minWithOrNull(compareBy({ it.pin?.removal != null }, { Math.abs(it.timeMillis - trip.endMillis) }))

    private fun isLeftBy(spot: Spot, trip: Trip): Boolean = isAtEndOf(spot, trip) && isNear(spot, trip.end)

    private fun isAtEndOf(spot: Spot, trip: Trip): Boolean = Math.abs(spot.timeMillis - trip.endMillis) <= rules.minStop.toMillis()

    private fun isNear(spot: Spot, place: Place): Boolean = metersBetween(spot.place, place) <= rules.nearMeters
}
