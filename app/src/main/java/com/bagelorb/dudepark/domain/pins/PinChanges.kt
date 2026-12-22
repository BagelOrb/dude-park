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

    /** What these did is final as a whole, also where it is dated just after the open period began. */
    private val doneTrips = trips.filter { it.endMillis <= open.tripsAfterMillis }

    /** Gone for good: no trip brings these back, or sets another in their place. */
    private val gone = spots.filter { spot -> spot.pin?.removal?.let(::isFinal) == true }
    private val candidates = spots - gone.toSet()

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

    private fun isFinal(removal: PinRemoval): Boolean = removal.by == PinRemoval.By.USER ||
        removal.atMillis < open.decisionsSinceMillis || doneTrips.any { isAtEndOf(removal.atMillis, it) }

    private fun follow(trip: Trip) {
        val own = here.firstOrNull { it.pin == null && isLeftBy(it, trip) } ?: ownOf(trip)
        take(trip.endMillis) { it != own && isLeftBy(it, trip) } // the end of a trip can shift a little between looks
        // Set where tracking was stopped, on the way.
        take(trip.endMillis) { it != own && it.timeMillis > trip.startMillis && it.timeMillis < trip.endMillis }
        take(trip.startMillis) { it.timeMillis <= trip.startMillis && trip.starts.any { start -> isNear(it, start) } }
        arrive(trip, own)
    }

    /** The pin at the end of [trip], [own] if it has one already, in place of older ones there. */
    private fun arrive(trip: Trip, own: Spot?) {
        val isDeleted = gone.any { isLeftBy(it, trip) }
        // A trip that may go on can have its pin already, from when tracking was stopped.
        if (!trip.ended && !isDeleted && own !in here) return
        take(trip.endMillis) { it != own && it.timeMillis <= trip.endMillis && isNear(it, trip.end) }
        if (isDeleted) return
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

    /** Whether a recent pin has its trip: one that is done, or, while the pin is there, one that may still go on. */
    private fun stands(spot: Spot): Boolean {
        val isParked = spot.pin?.removal == null
        return doneTrips.any { trip -> ownOf(trip) == spot && (isParked || gone.none { isLeftBy(it, trip) }) } ||
            (isParked && trips.any { isLeftBy(spot, it) })
    }

    /** The one pin of [trip] among those it can have left: rather one that is there. */
    private fun ownOf(trip: Trip): Spot? = candidates.filter { isLeftBy(it, trip) }
        .minWithOrNull(compareBy({ it.pin?.removal != null }, { Math.abs(it.timeMillis - trip.endMillis) }))

    /** For a trip before the open period the time is enough: it has its pin, even if its end now shows elsewhere. */
    private fun isLeftBy(spot: Spot, trip: Trip): Boolean =
        isAtEndOf(spot.timeMillis, trip) && (trip.endMillis < open.decisionsSinceMillis || isNear(spot, trip.end))

    private fun isAtEndOf(millis: Long, trip: Trip): Boolean = Math.abs(millis - trip.endMillis) < rules.minStop.toMillis()

    private fun isNear(spot: Spot, place: Place): Boolean = metersBetween(spot.place, place) <= rules.nearMeters
}
