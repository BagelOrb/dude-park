package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport

/**
 * A pin to store, of the tracked vehicle with [vehicleId], or of the one that its trip tells; with [takenMillis] one that a later trip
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
 * The stored pins that go, by id with the time of the trip that takes them; those whose removal is taken back, never one by the user;
 * the new ones; and the ids of the tracked vehicles of stored pins that had none, by that of the pin.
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
    /** The user corrected the log from here on, so that what they said about trips before that makes nothing after it final. */
    val reopenedMillis: Long? = null,
)

/**
 * What the [trips] (all of the log at hand, oldest first) change about the stored [pins], the removed ones among them. The same trips
 * give no more changes once these are stored. A trip takes the vehicle of its pin along, and leaves the tracked vehicles where it arrives
 * alone. One that took no pin leaves a guess. What was there when the user [said what a trip was with][ParkPin.tripSaidMillis] stays as it
 * was then: they had it before them. After a change of the [log][OpenPeriod.reopenedMillis] only what they said itself stays.
 */
fun pinChanges(
    pins: List<ParkPin>,
    trips: List<Trip>,
    rules: ParkPinRules,
    open: OpenPeriod,
): PinChanges {
    val perTransport = Transport.entries.map { transport ->
        val own = trips.filter { it.transport == transport }
        val stored = pins.filter { it.transport == transport }
        TransportPins(stored, own, rules, open.after(saidUntil(stored), rules)).changes(transport)
    }
    return PinChanges(
        removed = perTransport.fold(emptyMap()) { all, one -> all + one.removed },
        restored = perTransport.flatMap { it.restored }.toSet(),
        added = perTransport.flatMap { it.added },
        vehicles = perTransport.fold(emptyMap()) { all, one -> all + one.vehicles },
    )
}

/** The time of the last of the [pins] that was there when the user last said what a trip was with; null when they never did. */
private fun saidUntil(pins: List<ParkPin>): Long? = pins.mapNotNull { it.tripSaidMillis }.maxOrNull()
    ?.let { said -> pins.map { it.timeMillis }.filter { it <= said }.maxOrNull() }

/** This period as far as it is after the parking at [atMillis], whose trip can turn out to end a little later. */
private fun OpenPeriod.after(atMillis: Long?, rules: ParkPinRules): OpenPeriod = if (atMillis == null) {
    this
} else {
    val reopened = reopenedMillis ?: Long.MAX_VALUE
    copy(
        tripsAfterMillis = maxOf(tripsAfterMillis, minOf(atMillis + rules.minStop.toMillis(), reopened)),
        decisionsSinceMillis = maxOf(decisionsSinceMillis, minOf(atMillis + 1, reopened)),
    )
}

/** The pins of one transport, and what its trips make of them. */
private class TransportPins(
    stored: List<ParkPin>,
    private val trips: List<Trip>,
    private val rules: ParkPinRules,
    private val open: OpenPeriod,
) {
    /** A pin, stored ([pin]) or new, found at [place]. Its [vehicleId] is of a tracked vehicle, null for a guess. */
    private class Parking(val timeMillis: Long, val place: Place, var vehicleId: Long?, val pin: ParkPin? = null) {
        /** Of a new pin too, whose trip was with the vehicle of a pin that the user removed on the way: the pins don't show that. */
        var otherVehicleId: Long? = pin?.vehicle?.takeIf { !it.isTracked }?.id

        /** Differs from [place] when the user moved it. */
        val standsAt: Place = pin?.standsAt ?: place

        val isSetByHand: Boolean get() = pin?.isSet == true

        /** Whether the user said what the trip that ended here was with. */
        val isTripSaid: Boolean get() = pin?.tripSaidMillis != null

        /** See [ParkPin.seenMillis]. */
        val seenMillis: Long get() = pin?.seenMillis ?: timeMillis

        /** Whether the user has seen it standing there later. */
        fun isSaidAfter(atMillis: Long): Boolean = pin?.saidMillis.let { it != null && it > atMillis }
    }

    private val saidUntil = saidUntil(stored) ?: Long.MIN_VALUE
    private val parkings = stored.map { Parking(it.timeMillis, it.foundAt, it.trackedVehicle?.id, it) }

    /** What these did is final as a whole, also where it is dated just after the open period began. */
    private val doneTrips = trips.filter { it.endMillis <= open.tripsAfterMillis }

    /** What no trip ended at any more, as when the user merged its period into another class. */
    private val tripless = parkings.filter { parking ->
        parking.timeMillis >= open.decisionsSinceMillis && !parking.isSetByHand && trips.none { isLeftBy(parking, it) }
    }

    /**
     * Where a vehicle was before one of the [tripless]: that it had left there followed only from where it was next. Only once the user
     * has said what a trip was with, and not when they removed that next one or said which trip the vehicle left with.
     */
    private val resumed = tripless.filter { it.vehicleId != null && it.pin?.removal?.by != PinRemoval.By.USER }.mapNotNull { next ->
        (parkings - tripless.toSet()).filter { it.vehicleId == next.vehicleId && it.pin?.stood == true && it.timeMillis < next.timeMillis }
            .maxByOrNull { it.timeMillis }?.takeIf { followsFrom(it.pin?.removal, next) }
    }.toSet()

    /** Gone for good: no trip brings these back, or sets another in their place. */
    private val gone = parkings.filter { it !in resumed && it.pin?.removal?.let(::isFinal) == true }
    private val candidates = parkings - gone.toSet()

    /** The pins that are there, up to the trip looked at. */
    private val here = candidates.filterTo(mutableListOf()) { it.timeMillis < open.decisionsSinceMillis || stands(it) }
    private val takenAt = mutableMapOf<Parking, Long>()

    /** Set in this look. One that a later trip took again is stored too: a next look must see that the trip has taken its pin. */
    private val new = mutableListOf<Parking>()

    fun changes(transport: Transport): PinChanges {
        trips.filter { it.endMillis > open.tripsAfterMillis }.forEach(::follow)
        return PinChanges(
            removed = parkings.filter { it !in here && it.pin?.removal?.by != PinRemoval.By.USER }
                .mapNotNull { parking -> goneAt(parking)?.let { checkNotNull(parking.pin).id to it } }.toMap(),
            restored = here
                .filter { it !in resumed || here.none { other -> other.vehicleId == it.vehicleId && other.timeMillis > it.timeMillis } }
                .mapNotNull { it.pin }.filter { it.removal != null }
                .map { it.id }.toSet(),
            added = new.filter { it in here || checkNotNull(takenAt[it]) > it.timeMillis }
                .map { NewPin(transport, it.timeMillis, it.place, takenAt[it], it.vehicleId ?: it.otherVehicleId) },
            vehicles = parkings.mapNotNull { parking ->
                val pin = parking.pin?.takeIf { it.trackedVehicle == null && !parking.isTripSaid } ?: return@mapNotNull null
                parking.vehicleId?.let { pin.id to it }
            }.toMap(),
        )
    }

    /**
     * When [parking], which isn't there, went, if that isn't stored yet. What no trip ended at went as it came, also when a later trip
     * had taken it: nothing stood there.
     */
    private fun goneAt(parking: Parking): Long? {
        val pin = checkNotNull(parking.pin)
        return when {
            !pin.stood -> takenAt[parking]?.takeIf { it > pin.timeMillis }
            parking in tripless -> pin.timeMillis.takeUnless { saidUntil == Long.MIN_VALUE && pin.removal?.by == PinRemoval.By.CORRECTION }
            pin.removal == null -> takenAt[parking] ?: pin.timeMillis
            else -> takenAt[parking]?.takeIf { trips.none { trip -> rules.isAtEitherEndOf(pin.removal.atMillis, trip) } }
        }
    }

    private fun followsFrom(removal: PinRemoval?, next: Parking): Boolean = saidUntil > Long.MIN_VALUE &&
        removal?.by == PinRemoval.By.CORRECTION && removal.atMillis < next.timeMillis &&
        trips.none { rules.isAtStartOf(removal.atMillis, it) }

    private fun isFinal(removal: PinRemoval): Boolean = removal.by != PinRemoval.By.TRIP ||
        removal.atMillis < open.decisionsSinceMillis || doneTrips.any { rules.isAtEndOf(removal.atMillis, it) }

    private fun follow(trip: Trip) {
        val found = here.firstOrNull { it.pin == null && isLeftBy(it, trip) } ?: ownOf(trip)
        // The end of a trip can shift a little between looks.
        take(trip.endMillis) { it != found && !it.isSetByHand && isLeftBy(it, trip) }
        // Set where tracking was stopped, on the way.
        val wentOn = take(trip.endMillis) {
            it != found && !it.isSetByHand && it.timeMillis > trip.startMillis && it.timeMillis < trip.endMillis
        }
        val left = leave(trip)
        val others = wentOn + listOfNotNull(left)
        // What the user set beside the end is of this trip, unless that is known to be with another vehicle.
        val isOther = found?.isSetByHand == true && others.any { it.vehicleId != null && it.vehicleId != found.vehicleId }
        arrive(trip, found.takeUnless { isOther }, others)
    }

    /**
     * [trip] takes the one pin closest to where it most likely began, among those near any place it can have begun at. When its pin is
     * gone for good, by an earlier look or as the user removed it on the way, it takes no other: that would be the pin of something
     * else. Returns the one it took, now or earlier, or that the user removed on the way.
     */
    private fun leave(trip: Trip): Parking? {
        val notTaken = correctedAt(trip)
        val notTakenIds = notTaken.mapNotNull { it.vehicleId }
        knownOf(gone.filter { isTakenAtStartOf(trip, it) && it.vehicleId !in notTakenIds }, trip).firstOrNull()?.let { return it }
        if (notTaken.isNotEmpty()) return null
        // The trip starts at the last loc before the ride: the user can have said something about the pin after that and then driven off.
        val leftBy = trip.startMillis + rules.minStop.toMillis()
        val removedSince = gone.filter { parking -> parking.pin?.removal.let { it != null && it.atMillis > trip.startMillis } }
        val closest = (here.filterNot { it.isSaidAfter(leftBy) || hasMovedOn(it, trip) } + removedSince)
            .filter { it.timeMillis <= trip.startMillis && metersToStart(it.standsAt, trip) <= rules.reachMeters }
            .let { knownOf(it, trip) }
            .closest(rules.nearMeters, isTracked = { it.vehicleId != null }) { metersBetween(it.standsAt, trip.starts.first()) }
        take(trip.startMillis, saidUntil = leftBy) { it == closest }
        return closest?.takeIf { it !in gone || it.pin?.removal?.by == PinRemoval.By.USER }
    }

    /**
     * Those of the [parkings] that [trip] can have left with, after what the user said: only the vehicle that they said it was with, and
     * rather the one that it was with when they said something about another trip, but no other tracked one. One that is only
     * [back][resumed] isn't taken by a later trip that was with another.
     */
    private fun knownOf(parkings: List<Parking>, trip: Trip): List<Parking> {
        val ends = this.parkings.filter { isLeftBy(it, trip) }
        val end = ends.filter { it.timeMillis <= saidUntil }.maxByOrNull { it.isTripSaid }
            ?: return parkings.filterNot { it in resumed && ends.any { end -> end.vehicleId != null && end.vehicleId != it.vehicleId } }
        val same = parkings.filter { it.vehicleId == end.vehicleId }
        return if (end.isTripSaid || same.isNotEmpty()) same else parkings.filter { it.vehicleId == null || end.vehicleId == null }
    }

    /**
     * Whether the vehicle of [parking] stood somewhere else by the time [trip] began, so that it can't have left from here. What the user
     * said about it since the trip is about now.
     */
    private fun hasMovedOn(parking: Parking, trip: Trip): Boolean {
        val ignored = if (parking in resumed) tripless.toSet() else emptySet()
        return parking.vehicleId != null && (gone + candidates + here + takenAt.keys - ignored).any {
            it.vehicleId == parking.vehicleId && it.seenMillis > parking.seenMillis && it.timeMillis <= trip.startMillis &&
                it.pin?.stood != false && !it.isSaidAfter(trip.startMillis + rules.minStop.toMillis())
        }
    }

    private fun isTakenAtStartOf(trip: Trip, parking: Parking): Boolean {
        val removal = parking.pin?.removal ?: return false
        return removal.by != PinRemoval.By.USER && parking.timeMillis <= trip.startMillis && rules.isAtStartOf(removal.atMillis, trip)
    }

    /** The pins that the user said [trip] was not with, as the app had thought. It took the pin they pointed out instead, if any. */
    private fun correctedAt(trip: Trip): List<Parking> =
        parkings.filter { parking -> parking.pin?.keptMillis?.let { rules.isAtStartOf(it, trip) } == true }

    /** From [place] to the nearest one the [trip] can have begun at; infinite when that is unknown. */
    private fun metersToStart(place: Place, trip: Trip): Double =
        trip.starts.minOfOrNull { metersBetween(place, it) } ?: Double.POSITIVE_INFINITY

    /** The pin at the end of [trip], [own] if it has one already, in place of older ones there. The trip was with what stood at [left]. */
    private fun arrive(trip: Trip, own: Parking?, left: List<Parking>) {
        val goneHere = gone.filter { isLeftBy(it, trip) }
        val isDeleted = goneHere.isNotEmpty()
        // A trip that may go on can have its pin already, from when tracking was stopped.
        if (!trip.ended && !isDeleted && own !in here) return
        // The end can have shifted since the user said which one it is.
        val sameEnd = candidates.filter { rules.isAtEndOf(it.timeMillis, trip) && (it == own || !it.isSetByHand) }
        val vehicleId = (listOfNotNull(own) + sameEnd + goneHere + left).firstNotNullOfOrNull { it.vehicleId }
        val near = standingAtEndOf(trip) - setOfNotNull(own)
        (goneHere + listOfNotNull(own)).filter { it.vehicleId == null && !it.isTripSaid }.forEach { it.vehicleId = vehicleId }
        // Where a vehicle was before the user set it here says nothing about this trip.
        val arrivedId = vehicleId.takeUnless { own?.isSetByHand == true }
        take(trip.endMillis) { isLeftBehind(it, trip, arrivedId) }
        take(trip.endMillis) { it in near && (it.vehicleId == null || it.vehicleId == arrivedId || isReplacedBy(trip, it)) }
        if (isDeleted) return
        if (own == null) {
            val parking = Parking(trip.endMillis, trip.end, vehicleId)
            parking.otherVehicleId = left.firstOrNull { it.pin?.removal?.by == PinRemoval.By.USER }?.otherVehicleId
            new += parking
            here += parking
        } else if (own !in here) {
            here += own
        }
    }

    /**
     * Whether the vehicle that [arrived][arrivedId] with [trip] was still thought to be at [parking], as when the user undid the merge that
     * had put it back there. Only once they have said what a trip was with, as only then it is put back.
     */
    private fun isLeftBehind(parking: Parking, trip: Trip, arrivedId: Long?): Boolean = saidUntil > Long.MIN_VALUE &&
        arrivedId != null && parking.vehicleId == arrivedId && parking.timeMillis < trip.startMillis

    /** What [trip] can find where it arrives, and not what the user has seen standing there since. */
    private fun standingAtEndOf(trip: Trip): List<Parking> =
        here.filter { it.timeMillis <= trip.endMillis && rules.isNear(it.standsAt, trip.end) && !it.isSaidAfter(trip.endMillis) }

    /** An earlier look had [trip] replace the pin. Which vehicle it was may have been said since, but it is still gone. */
    private fun isReplacedBy(trip: Trip, parking: Parking): Boolean =
        parking.pin?.removal?.let { rules.isAtEndOf(it.atMillis, trip) } == true

    /** Takes the pins that are [taken], and returns them. Not one the user said stands there after [saidUntil]: then it was another. */
    private fun take(atMillis: Long, saidUntil: Long = atMillis, taken: (Parking) -> Boolean): List<Parking> {
        val going = here.filter { taken(it) && !it.isSaidAfter(saidUntil) }
        here -= going.toSet()
        going.forEach { takenAt[it] = atMillis }
        return going
    }

    /**
     * Whether a recent pin has its trip, which one set by hand doesn't need: one that is done, or, while the pin is there, one that may
     * still go on.
     */
    private fun stands(parking: Parking): Boolean {
        if (parking.isSetByHand) return true
        val isParked = parking.pin?.removal == null
        return doneTrips.any { trip -> ownOf(trip) == parking && (isParked || gone.none { isLeftBy(it, trip) }) } ||
            (isParked && trips.any { isLeftBy(parking, it) })
    }

    /** The one pin of [trip] among those it can have left: rather one that is there, and that the user added something to. */
    private fun ownOf(trip: Trip): Parking? = candidates.filter { isLeftBy(it, trip) }
        .minWithOrNull(compareBy({ it.pin?.removal != null }, { it.pin?.hasDetails != true }, { Math.abs(it.timeMillis - trip.endMillis) }))

    /**
     * For a trip before the open period the time is enough: it has its pin, even if its end now shows elsewhere. So it is for a pin that
     * the user has added something to.
     */
    private fun isLeftBy(parking: Parking, trip: Trip): Boolean = rules.isAtEndOf(parking.timeMillis, trip) &&
        (trip.endMillis < open.decisionsSinceMillis || parking.pin?.hasDetails == true || rules.isNear(parking.place, trip.end))
}

private fun ParkPinRules.isNear(place: Place, other: Place): Boolean = metersBetween(place, other) <= nearMeters

private fun ParkPinRules.isAtEitherEndOf(millis: Long, trip: Trip): Boolean =
    isAtStartOf(millis, trip) || isAtEndOf(millis, trip)

private fun ParkPinRules.isAtEndOf(millis: Long, trip: Trip): Boolean = Math.abs(millis - trip.endMillis) < minStop.toMillis()

private fun ParkPinRules.isAtStartOf(millis: Long, trip: Trip): Boolean = Math.abs(millis - trip.startMillis) < minStop.toMillis()

/** The closest by [meters], but a tracked vehicle rather than a guess that is less than [nearMeters] closer. */
private fun <T> List<T>.closest(nearMeters: Double, isTracked: (T) -> Boolean, meters: (T) -> Double): T? {
    val (tracked, guesses) = partition(isTracked)
    val vehicle = tracked.minByOrNull(meters)
    val guess = guesses.minByOrNull(meters)
    if (vehicle == null || guess == null) return vehicle ?: guess
    return if (meters(guess) + nearMeters < meters(vehicle)) guess else vehicle
}
