package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval

/** When a trip took the pin, by what the app or the user said; null when it is there or nothing stood there. */
internal val ParkPin.takenMillis: Long? get() = removal?.takeIf { stood }?.atMillis

/** Whether [pin] went as a trip ended at this one: an older pin there, or one from a stop on the way. */
internal fun ParkPin.replaced(pin: ParkPin): Boolean = pin.id != id && pin.takenMillis == timeMillis

internal fun ParkPin.isWithin(meters: Double, place: Place): Boolean = metersBetween(standsAt, place) <= meters

/**
 * Which of the [pins], all of one transport, the app thinks are of the same vehicle, one parking after the other, as the trips between
 * them took and left them. A pin is never closer to the right one than [reachMeters], or the trip would have taken that.
 */
internal class PinChain(private val pins: List<ParkPin>, private val reachMeters: Double) {
    /** The pins that the trips to [pin] took, one after the other, the latest first: as far back as the app thinks it was the same one. */
    fun tripsTo(pin: ParkPin): List<ParkPin> = generateSequence(pin, ::takenByTripTo).drop(1).toList()

    private fun takenByTripTo(pin: ParkPin): ParkPin? {
        // A trip that took none was thought to be with what stood where it arrived, wherever the user put its own pin since.
        val stoodThere = earlierOf(pin).filter { pin.replaced(it) && it.isWithin(reachMeters, pin.foundAt) }
            .maxWithOrNull(compareBy({ it.trackedVehicle?.id == pin.trackedVehicle?.id }, { it.timeMillis }))
        return takenWhereItBegan(pin) ?: stoodThere
    }

    private fun takenWhereItBegan(pin: ParkPin): ParkPin? = earlierOf(pin)
        .filter { !pin.replaced(it) && (it.takenMillis ?: Long.MAX_VALUE) < pin.timeMillis }.maxByOrNull { it.takenMillis ?: 0 }
        ?.takeIf { !isReplaced(it) && !hasTripEnded(checkNotNull(it.takenMillis), pin) && !stoodElsewhere(it) }

    /** Whether the user set the vehicle of [taken] somewhere else since, and so said that the trip which took it was another's. */
    private fun stoodElsewhere(taken: ParkPin): Boolean = pins.any {
        it.isSet && it.keptMillis != null && it.keptMillis == taken.takenMillis && it.trackedVehicle?.id == taken.trackedVehicle?.id
    }

    /** The pins from before [pin] that can be of the same vehicle. */
    private fun earlierOf(pin: ParkPin): List<ParkPin> {
        val vehicle = pin.trackedVehicle?.id

        // One nothing was said about too: the user can have said what one of the two is of since the trip. What is or was of a removed
        // vehicle is known.
        fun isSame(other: ParkPin) = if (pin.vehicle?.isFormer == true || other.vehicle?.isFormer == true) {
            pin.vehicle?.id == other.vehicle?.id
        } else {
            vehicle == null || other.trackedVehicle.let { it == null || it.id == vehicle }
        }
        return pins.filter { it.stood && it.timeMillis < pin.timeMillis && isSame(it) }
    }

    /**
     * The pin that the trip to [pin] took, and those that went where it arrived, as the app thought they were of the same one. Not those
     * of which the user said that they weren't.
     */
    fun connectedBefore(pin: ParkPin): List<ParkPin> =
        listOfNotNull(takenWhereItBegan(pin)) + pins.filter { pin.replaced(it) && it.removal?.by == PinRemoval.By.TRIP }

    fun isReplaced(pin: ParkPin): Boolean = pins.any { it.replaced(pin) }

    /** Whether no trip ended between [atMillis] and [pin]. */
    fun isFirstSince(atMillis: Long, pin: ParkPin): Boolean =
        atMillis < pin.timeMillis && pins.none { it.isEndOfTrip && it.timeMillis > atMillis && it.timeMillis < pin.timeMillis }

    /**
     * Whether a trip that began at [fromMillis] ended before the one to [pin] began, as another pin shows, whatever that is of. Not one
     * that was given up where the trip to [pin] went on.
     */
    private fun hasTripEnded(fromMillis: Long, pin: ParkPin): Boolean = pins.any {
        it.isEndOfTrip && it.timeMillis > fromMillis && it.timeMillis < pin.timeMillis &&
            (!pin.replaced(it) || it.isWithin(reachMeters, pin.foundAt))
    }

    /** Whether a trip ended here, also when the user took the pin away since. */
    private val ParkPin.isEndOfTrip: Boolean get() = stood || removal?.by == PinRemoval.By.USER
}
