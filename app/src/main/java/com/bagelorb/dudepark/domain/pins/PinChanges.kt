package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport

/**
 * A pin to store, of the vehicle with [vehicleId] if that is known, or if only its trip tells; with [takenMillis] one that a later trip
 * has already taken again.
 */
data class NewPin(
    val transport: Transport,
    val timeMillis: Long,
    val place: Place,
    val takenMillis: Long? = null,
    val vehicleId: Long? = null,
)

/**
 * The stored pins that go, by id with the time of the trip that takes them; those whose removal is taken back; the new ones; and the ids
 * of the known vehicles of stored pins that had none, by that of the pin.
 */
data class PinChanges(
    val removed: Map<Long, Long>,
    val restored: Set<Long>,
    val added: List<NewPin>,
    val vehicles: Map<Long, Long> = emptyMap(),
) {
    val isEmpty: Boolean get() = removed.isEmpty() && restored.isEmpty() && added.isEmpty() && vehicles.isEmpty()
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
 * give no more changes once these are stored. A trip takes the vehicle of its pin along, and leaves other vehicles where it arrives alone.
 * The [marks] never change; with [ParkPinRules.onlyMove] a trip can leave from one.
 */
fun pinChanges(
    pins: List<ParkPin>,
    marks: List<ParkingMark>,
    trips: List<Trip>,
    rules: ParkPinRules,
    open: OpenPeriod,
): PinChanges {
    val perTransport = Transport.entries.map { transport ->
        val own = trips.filter { it.transport == transport }
        TransportPins(pins.filter { it.transport == transport }, marks, own, rules, open).changes(transport)
    }
    return PinChanges(
        removed = perTransport.fold(emptyMap()) { all, one -> all + one.removed },
        restored = perTransport.flatMap { it.restored }.toSet(),
        added = perTransport.flatMap { it.added },
        vehicles = perTransport.fold(emptyMap()) { all, one -> all + one.vehicles },
    )
}

/** The pins of one transport, and what its trips make of them. */
private class TransportPins(
    stored: List<ParkPin>,
    private val marks: List<ParkingMark>,
    private val trips: List<Trip>,
    private val rules: ParkPinRules,
    private val open: OpenPeriod,
) {
    /** A pin, stored ([pin]) or new, found at [place]. Its [vehicleId] can still become known. */
    private class Spot(val timeMillis: Long, val place: Place, var vehicleId: Long?, val pin: ParkPin? = null) {
        /** Of a new pin too, whose trip was with the vehicle of a pin that the user removed on the way: the pins don't show that. */
        var unknownVehicleId: Long? = pin?.vehicle?.takeIf { !it.isKnown }?.id

        /** Differs from [place] when the user moved it. */
        val standsAt: Place = pin?.standsAt ?: place

        /** Whether the user has seen it standing there later. */
        fun isSaidAfter(atMillis: Long): Boolean = pin?.saidMillis.let { it != null && it > atMillis }
    }

    private val spots = stored.map { Spot(it.timeMillis, it.foundAt, it.knownVehicle?.id, it) }

    /** What these did is final as a whole, also where it is dated just after the open period began. */
    private val doneTrips = trips.filter { it.endMillis <= open.tripsAfterMillis }

    /** Gone for good: no trip brings these back, or sets another in their place. */
    private val gone = spots.filter { spot -> spot.pin?.removal?.let(::isFinal) == true }
    private val candidates = spots - gone.toSet()

    /** The pins that are there, up to the trip looked at. */
    private val here = candidates.filterTo(mutableListOf()) { it.timeMillis < open.decisionsSinceMillis || stands(it) }
    private val takenAt = mutableMapOf<Spot, Long>()

    /** Set in this look. One that a later trip took again is stored too: a next look must see that the trip has taken its pin. */
    private val new = mutableListOf<Spot>()

    fun changes(transport: Transport): PinChanges {
        trips.filter { it.endMillis > open.tripsAfterMillis }.forEach(::follow)
        return PinChanges(
            removed = candidates.filter { it.pin?.removal == null && it !in here }
                .associate { checkNotNull(it.pin).id to (takenAt[it] ?: it.timeMillis) },
            restored = here.mapNotNull { it.pin }.filter { it.removal != null }.map { it.id }.toSet(),
            added = new.filter { it in here || it.hasStood() }
                .map { NewPin(transport, it.timeMillis, it.place, takenAt[it], it.vehicleId ?: it.unknownVehicleId) },
            vehicles = spots.mapNotNull { spot ->
                val pin = spot.pin?.takeIf { it.knownVehicle == null } ?: return@mapNotNull null
                spot.vehicleId?.let { pin.id to it }
            }.toMap(),
        )
    }

    private fun Spot.hasStood(): Boolean = takenAt[this].let { it != null && it > timeMillis }

    private fun isFinal(removal: PinRemoval): Boolean = removal.by != PinRemoval.By.TRIP ||
        removal.atMillis < open.decisionsSinceMillis || doneTrips.any { isAtEndOf(removal.atMillis, it) }

    private fun follow(trip: Trip) {
        val own = here.firstOrNull { it.pin == null && isLeftBy(it, trip) } ?: ownOf(trip)
        take(trip.endMillis) { it != own && isLeftBy(it, trip) } // the end of a trip can shift a little between looks
        // Set where tracking was stopped, on the way.
        val wentOn = take(trip.endMillis) { it != own && it.timeMillis > trip.startMillis && it.timeMillis < trip.endMillis }
        val left = leave(trip)
        val hasTaken = left != null && (left in takenAt || isTakenAtStartOf(trip, left))
        val hasMoved = wentOn.isNotEmpty() || hasTaken || isCorrected(trip)
        if (hasMoved || !rules.onlyMove || leavesFromMark(trip)) {
            arrive(trip, own, wentOn + listOfNotNull(left))
        } else if (here.any { isTakenAtStartOf(trip, it) }) {
            here -= setOfNotNull(own) // the pin it was moved from is back
        }
    }

    /**
     * [trip] takes the one pin closest to where it most likely began, among those near any place it can have begun at. When its pin is
     * gone for good, by an earlier look or as the user removed it on the way, it takes no other: that would be the pin of something
     * else. Returns the one it took, now or earlier, or that the user removed on the way.
     */
    private fun leave(trip: Trip): Spot? {
        gone.firstOrNull { isTakenAtStartOf(trip, it) }?.let { return it }
        if (isCorrected(trip)) return null
        // The trip starts at the last loc before the ride: the user can have said something about the pin after that and then driven off.
        val leftBy = trip.startMillis + rules.minStop.toMillis()
        val removedSince = gone.filter { spot -> spot.pin?.removal.let { it != null && it.atMillis > trip.startMillis } }
        val closest = (here.filterNot { it.isSaidAfter(leftBy) } + removedSince)
            .filter { it.timeMillis <= trip.startMillis && metersToStart(it.standsAt, trip) <= rules.reachMeters }
            .minByOrNull { metersBetween(it.standsAt, trip.starts.first()) }
        take(trip.startMillis, saidUntil = leftBy) { it == closest }
        return closest?.takeIf { it !in gone || it.pin?.removal?.by == PinRemoval.By.USER }
    }

    /** Whether [trip] began at the last mark, and nothing was parked elsewhere since. A mark doesn't tell its transport: any will do. */
    private fun leavesFromMark(trip: Trip): Boolean {
        val mark = marks.filter { it.timeMillis <= trip.startMillis && it.createdMillis <= trip.startMillis }
            .maxWithOrNull(compareBy({ it.createdMillis }, { it.timeMillis })) ?: return false
        val isOutOfDate = (gone + candidates + here).any { spot ->
            spot.timeMillis > mark.timeMillis && spot.timeMillis <= trip.startMillis &&
                (spot.pin == null || (spot.pin.stood && spot.pin.createdMillis > mark.createdMillis))
        }
        return !isOutOfDate && metersToStart(Place(mark.latitude, mark.longitude), trip) <= rules.reachMeters
    }

    private fun isTakenAtStartOf(trip: Trip, spot: Spot): Boolean {
        val removal = spot.pin?.removal ?: return false
        return removal.by != PinRemoval.By.USER && spot.timeMillis <= trip.startMillis && isAtStartOf(removal.atMillis, trip)
    }

    /** Whether the user said that [trip] was with another than the app had thought. It took the pin they pointed out, if any. */
    private fun isCorrected(trip: Trip): Boolean = spots.any { spot -> spot.pin?.keptMillis?.let { isAtStartOf(it, trip) } == true }

    private fun isAtStartOf(millis: Long, trip: Trip): Boolean = Math.abs(millis - trip.startMillis) < rules.minStop.toMillis()

    /** From [place] to the nearest one the [trip] can have begun at; infinite when that is unknown. */
    private fun metersToStart(place: Place, trip: Trip): Double =
        trip.starts.minOfOrNull { metersBetween(place, it) } ?: Double.POSITIVE_INFINITY

    /** The pin at the end of [trip], [own] if it has one already, in place of older ones there. The trip was with what stood at [left]. */
    private fun arrive(trip: Trip, own: Spot?, left: List<Spot>) {
        val goneHere = gone.filter { isLeftBy(it, trip) }
        val isDeleted = goneHere.isNotEmpty()
        // A trip that may go on can have its pin already, from when tracking was stopped.
        if (!trip.ended && !isDeleted && own !in here) return
        // The end can have shifted since the user said which one it is.
        val sameEnd = candidates.filter { isAtEndOf(it.timeMillis, trip) }
        val vehicleId = (listOfNotNull(own) + sameEnd + goneHere + left).firstNotNullOfOrNull { it.vehicleId }
        val near = standingAtEndOf(trip) - setOfNotNull(own)
        // Which one drove is unknown when it took no pin: then it is the one that stood here last. Once its own pin is gone, it is too
        // late to say.
        val stoodHere = near.filter { it.vehicleId != null }.maxByOrNull { it.timeMillis }
        val arrivedId = vehicleId ?: stoodHere?.vehicleId?.takeIf { left.isEmpty() && !isDeleted }
        (goneHere + listOfNotNull(own)).filter { it.vehicleId == null }.forEach { it.vehicleId = arrivedId }
        take(trip.endMillis) { it in near && (it.vehicleId == null || it.vehicleId == arrivedId || isReplacedBy(trip, it)) }
        if (isDeleted) return
        if (own == null) {
            val spot = Spot(trip.endMillis, trip.end, arrivedId)
            spot.unknownVehicleId = left.firstOrNull { it.pin?.removal?.by == PinRemoval.By.USER }?.unknownVehicleId
            new += spot
            here += spot
        } else if (own !in here) {
            here += own
        }
    }

    /** What [trip] can find where it arrives, and not what the user has seen standing there since. */
    private fun standingAtEndOf(trip: Trip): List<Spot> =
        here.filter { it.timeMillis <= trip.endMillis && isNear(it.standsAt, trip.end) && !it.isSaidAfter(trip.endMillis) }

    /** An earlier look had [trip] replace the pin. Which vehicle it was may have been said since, but it is still gone. */
    private fun isReplacedBy(trip: Trip, spot: Spot): Boolean = spot.pin?.removal?.let { isAtEndOf(it.atMillis, trip) } == true

    /** Takes the pins that are [taken], and returns them. Not one the user said stands there after [saidUntil]: then it was another. */
    private fun take(atMillis: Long, saidUntil: Long = atMillis, taken: (Spot) -> Boolean): List<Spot> {
        val going = here.filter { taken(it) && !it.isSaidAfter(saidUntil) }
        here -= going.toSet()
        going.forEach { takenAt[it] = atMillis }
        return going
    }

    /** Whether a recent pin has its trip: one that is done, or, while the pin is there, one that may still go on. */
    private fun stands(spot: Spot): Boolean {
        val isParked = spot.pin?.removal == null
        return doneTrips.any { trip -> ownOf(trip) == spot && (isParked || gone.none { isLeftBy(it, trip) }) } ||
            (isParked && trips.any { isLeftBy(spot, it) })
    }

    /** The one pin of [trip] among those it can have left: rather one that is there, and that the user added something to. */
    private fun ownOf(trip: Trip): Spot? = candidates.filter { isLeftBy(it, trip) }
        .minWithOrNull(compareBy({ it.pin?.removal != null }, { it.pin?.hasDetails != true }, { Math.abs(it.timeMillis - trip.endMillis) }))

    /**
     * For a trip before the open period the time is enough: it has its pin, even if its end now shows elsewhere. So it is for a pin that
     * the user has added something to.
     */
    private fun isLeftBy(spot: Spot, trip: Trip): Boolean = isAtEndOf(spot.timeMillis, trip) &&
        (trip.endMillis < open.decisionsSinceMillis || spot.pin?.hasDetails == true || isNear(spot.place, trip.end))

    private fun isAtEndOf(millis: Long, trip: Trip): Boolean = Math.abs(millis - trip.endMillis) < rules.minStop.toMillis()

    private fun isNear(place: Place, other: Place): Boolean = metersBetween(place, other) <= rules.nearMeters
}
