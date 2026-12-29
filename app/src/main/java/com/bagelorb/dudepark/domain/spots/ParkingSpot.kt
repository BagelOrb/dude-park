package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.model.isGuess
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.isWithin
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.metersBetween
import com.bagelorb.dudepark.domain.pins.standsAt
import java.time.Duration

/** What a parking spot is known from, and thereby which one it is. */
sealed interface SpotSource {
    /** A park pin: where a trip ended, or where the user put a vehicle. */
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

/** Whether the app only thinks that something was parked here, and that it was no tracked vehicle. */
val ParkingSpot.isGuess: Boolean get() = transport != null && vehicle.isGuess

/**
 * The answer to "where did I park?", for each tracked vehicle: what is [parked] now, which can be a parking mark too, and what
 * has [left] its last place, each the newest first, and those [without a place][unplaced] yet. After them come the [guesses].
 */
data class CurrentSpots(
    val parked: List<ParkingSpot> = emptyList(),
    val left: List<ParkingSpot> = emptyList(),
    val unplaced: List<Vehicle> = emptyList(),
    val guesses: List<ParkingSpot> = emptyList(),
)

/**
 * What the stored [pins] (the removed ones among them) and [marks] say about now: the last place of each of the tracked [vehicles],
 * the parking mark made last and, if [showsGuesses], for each transport a guess that is newer than the last places of those: an older
 * one can be of a bus. A mark holds until a later trip sets a pin, or the user does: that a pin is older or was stored earlier takes
 * nothing from the user's word, and neither does one where nothing [stood][ParkPin.stood]. The mark and guesses within [nearMeters] of
 * what stands there already are the same spot and not shown beside it. A guess that has left is only there when there is nothing else.
 */
fun currentSpots(
    pins: List<ParkPin>,
    marks: List<ParkingMark>,
    vehicles: List<Vehicle>,
    nearMeters: Double,
    showsGuesses: Boolean,
): CurrentSpots {
    val (placed, unplaced) = vehicles.filter { it.isTracked }.map { it to lastPinOf(pins, it.id) }.partition { it.second != null }
    val (parkedTracked, leftTracked) = placed.mapNotNull { it.second }.partition { it.removal == null }
    val trackedSpots = parkedTracked.mapNotNull { it.toSpot() }
    val mark = marks.maxWithOrNull(compareBy({ it.createdMillis }, { it.timeMillis }))
        ?.takeIf { mark -> pins.none { it.ends(mark) } }?.toSpot()?.takeIf { mark -> trackedSpots.none { it.isNear(mark, nearMeters) } }
    val guesses = (if (showsGuesses) newestGuesses(pins, parkedTracked + leftTracked, nearMeters) else emptyList())
        .mapNotNull { it.toSpot() }
        .filterNot { mark != null && it.isNear(mark, nearMeters) }
    val current = CurrentSpots(
        (trackedSpots + listOfNotNull(mark)).sortedByDescending { it.timeMillis },
        leftTracked.mapNotNull { it.toSpot() }.sortedByDescending { it.leftMillis },
        unplaced.map { it.first },
        guesses.sortedByDescending { it.timeMillis },
    )
    if (current != CurrentSpots() || !showsGuesses) return current
    val last = pins.filter { it.stood }.maxByOrNull { it.timeMillis }
    return current.copy(guesses = listOfNotNull(last?.takeIf { it.removal?.by == PinRemoval.By.TRIP && it.vehicle.isGuess }?.toSpot()))
}

/** For each transport its newest parked pin, if that is a guess, later than the last ones of the [tracked] vehicles and not beside one. */
private fun newestGuesses(pins: List<ParkPin>, tracked: List<ParkPin>, nearMeters: Double): List<ParkPin> = Transport.entries.mapNotNull {
    pins.filter { pin -> pin.transport == it && pin.removal == null }.maxByOrNull { pin -> pin.timeMillis }
}.filter { guess ->
    guess.vehicle.isGuess && tracked.filter { it.transport == guess.transport }.none {
        it.timeMillis > guess.timeMillis || (it.removal == null && it.isWithin(nearMeters, guess.standsAt))
    }
}

private fun ParkPin.ends(mark: ParkingMark): Boolean {
    val said = saidMillis
    val isLater = timeMillis > mark.timeMillis && createdMillis > mark.createdMillis
    return stood && (isLater || (isSet && said != null && said > mark.createdMillis))
}

fun ParkingSpot.isNear(other: ParkingSpot, meters: Double): Boolean = metersBetween(place, other.place) <= meters
