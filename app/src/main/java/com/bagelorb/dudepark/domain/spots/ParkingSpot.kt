package com.bagelorb.dudepark.domain.spots

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.metersBetween
import java.time.Duration

/** What a parking spot is known from, and thereby which one it is. */
sealed interface SpotSource {
    /** A park pin: the app's own guess. */
    data class Pin(val id: Long) : SpotSource

    /** A parking mark: the user's word. */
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
 * What the stored [pins] (the removed ones among them) and [marks] say about now: the newest parked pin of each known vehicle, that of a
 * transport if it has none, and the parking mark made last. An older pin without a known vehicle can be of a bus, so it isn't shown.
 * A mark holds until a later trip sets a pin: that a pin is older or was stored earlier takes nothing from the user's word, and
 * neither does one where nothing [stood][ParkPin.stood]. A pin within [nearMeters] of the mark is the same spot and not shown beside
 * it.
 */
fun currentSpots(pins: List<ParkPin>, marks: List<ParkingMark>, nearMeters: Double): CurrentSpots {
    val mark = marks.maxWithOrNull(compareBy({ it.createdMillis }, { it.timeMillis }))
        ?.takeIf { mark -> pins.none { it.stood && it.timeMillis > mark.timeMillis && it.createdMillis > mark.createdMillis } }
        ?.toSpot()
    val parkedPins = Transport.entries.map { transport ->
        pins.filter { it.transport == transport && it.removal == null }.sortedByDescending { it.timeMillis }
            .distinctBy { it.knownVehicle?.id }
            .filterIndexed { index, pin -> index == 0 || pin.knownVehicle != null }
    }.flatten().mapNotNull { it.toSpot() }.filterNot { mark != null && it.isNear(mark, nearMeters) }
    val parked = (parkedPins + listOfNotNull(mark)).sortedByDescending { it.timeMillis }
    if (parked.isNotEmpty()) return CurrentSpots(parked)
    return CurrentSpots(emptyList(), pins.mapNotNull { it.toSpot() }.maxByOrNull { it.timeMillis }?.takeIf { it.leftMillis != null })
}

fun ParkingSpot.isNear(other: ParkingSpot, meters: Double): Boolean = metersBetween(place, other.place) <= meters
