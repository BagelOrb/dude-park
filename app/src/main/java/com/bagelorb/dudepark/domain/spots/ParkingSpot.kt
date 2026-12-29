package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.isWithin
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.standsAt
import java.time.Duration

/** What a parking spot is known from, and thereby which one it is. */
sealed interface SpotSource {
    /** A park pin: where a trip ended, or where the user set one of their vehicles. */
    data class Pin(val id: Long) : SpotSource

    /** A parking mark: the user's word about a place, but not about what is parked there. */
    data class Mark(val id: Long) : SpotSource

    /** A place where a ride may have ended although no pin says so. Nothing is stored for it, so it is known by what it is. */
    data class RideEnd(val transport: Transport, val timeMillis: Long, val place: Place) : SpotSource
}

/**
 * A place where something is, was or may have been parked at [timeMillis]. [transport] is null for a parking mark, which doesn't tell.
 */
data class ParkingSpot(
    val source: SpotSource,
    val timeMillis: Long,
    val place: Place,
    val transport: Transport?,
    /** When a trip left from here again; null while nothing is known of that. */
    val leftMillis: Long? = null,
    /** How long the phone stayed near after a ride ended here; only known for a [SpotSource.RideEnd]. */
    val stayed: Duration? = null,
    /** Which car or bicycle it is. */
    val vehicle: Vehicle? = null,
    /** What the user wrote about this parking. */
    val note: String? = null,
)

/**
 * The answer to "where did I park?": what is [parked] now, the newest first, and, only when that is nothing, the spot that was [left]
 * last.
 */
data class CurrentSpots(val parked: List<ParkingSpot>, val left: ParkingSpot? = null) {
    val isEmpty: Boolean get() = parked.isEmpty() && left == null
}

/**
 * What the stored [pins] (the removed ones among them) and [marks] say about now: where each of the user's own vehicles is parked, the
 * parking mark made last and, if [showsGuesses], for each transport a guess that is newer than the rest: an older one can be of a bus.
 * A mark holds until a later trip sets a pin, or the user does: that a pin is older or was stored earlier takes nothing from the
 * user's word, and neither does one where nothing [stood][ParkPin.stood]. Spots within [nearMeters] of the mark, and guesses of what
 * stands there already, are the same spot and not shown beside it.
 */
fun currentSpots(pins: List<ParkPin>, marks: List<ParkingMark>, nearMeters: Double, showsGuesses: Boolean): CurrentSpots {
    val mark = marks.maxWithOrNull(compareBy({ it.createdMillis }, { it.timeMillis }))
        ?.takeIf { mark -> pins.none { it.ends(mark) } }?.toSpot()
    val own = pins.mapNotNull { it.ownVehicle?.id }.distinct().mapNotNull { lastPinOf(pins, it) }
    val parkedOwn = own.filter { it.removal == null }
    val guesses = if (showsGuesses) newestGuesses(pins, parkedOwn, nearMeters) else emptyList()
    val parkedPins = (parkedOwn + guesses).mapNotNull { it.toSpot() }.filterNot { mark != null && it.isNear(mark, nearMeters) }
    val parked = (parkedPins + listOfNotNull(mark)).sortedByDescending { it.timeMillis }
    if (parked.isNotEmpty()) return CurrentSpots(parked)
    val last = (if (showsGuesses) pins else own).mapNotNull { it.toSpot() }.maxByOrNull { it.timeMillis }
    return CurrentSpots(emptyList(), last?.takeIf { it.leftMillis != null })
}

/** For each transport its newest parked pin, if that is a guess and none of the [own] ones there. */
private fun newestGuesses(pins: List<ParkPin>, own: List<ParkPin>, nearMeters: Double): List<ParkPin> = Transport.entries.mapNotNull {
    pins.filter { pin -> pin.transport == it && pin.removal == null }.maxByOrNull { pin -> pin.timeMillis }
}.filter { guess ->
    guess.ownVehicle == null && own.none { it.transport == guess.transport && it.isWithin(nearMeters, guess.standsAt) }
}

private fun ParkPin.ends(mark: ParkingMark): Boolean {
    val said = saidMillis
    val isLater = timeMillis > mark.timeMillis && createdMillis > mark.createdMillis
    return stood && (isLater || (isSet && said != null && said > mark.createdMillis))
}

fun ParkingSpot.isNear(other: ParkingSpot, meters: Double): Boolean = metersBetween(place, other.place) <= meters
