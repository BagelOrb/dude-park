package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle

/** Where the user says a vehicle stands, since [timeMillis]: at one of the pins, at another place the app [found][isFound], or anywhere. */
data class StandsAt(
    val timeMillis: Long,
    val place: Place,
    /** The pin that was there already, if any. */
    val pin: ParkPin? = null,
    /** Whether it is the end of a trip or ride, rather than a place the user pointed out. */
    val isFound: Boolean = false,
    val note: String? = null,
)

/**
 * The last place where the vehicle with [vehicleId] stood, as far as the [pins] tell: its only place, if it is still there. The user's
 * word that it stands somewhere goes before every place from before they said so.
 */
fun lastPinOf(pins: List<ParkPin>, vehicleId: Long): ParkPin? =
    pins.filter { it.vehicle?.id == vehicleId && it.stood }.maxWithOrNull(compareBy({ it.seenMillis }, { it.timeMillis }, { it.id }))

/**
 * The [pins] that change, as they are after the user said that [vehicle] stands [at] a place, which makes it a tracked one. It gets the pin
 * that is there, or a new one, whose id is 0, and no longer stands where the app had it. The trip that the app thought it made from the
 * place before, whether it is still going on or ended at the wrong pin, was with another vehicle; if the user points out that very
 * place, or one within [nearMeters] of it, it simply never left. Neither did a guess that turns out to be this vehicle. A place pointed
 * out that close to its pin is that pin moved.
 */
fun placeVehicle(pins: List<ParkPin>, vehicle: Vehicle, at: StandsAt, nearMeters: Double, nowMillis: Long): List<ParkPin> {
    val last = lastPinOf(pins, vehicle.id)
    val parked = last?.takeIf { it.removal == null && at.isAt(it, nearMeters) }
    val left = if (parked == null) last?.let { leftWrongly(pins, it, at) } else null
    val stayed = parked ?: left?.takeIf { at.isAt(it, nearMeters) }
    val there = at.pin?.takeIf { it.removal == null }
    val placed = when {
        stayed == null -> at.pin?.takeIf { it.transport == vehicle.transport && canStillStand(it) } ?: newPin(pins, vehicle, at, nowMillis)
        stayed.id == at.pin?.id -> stayed
        else -> stayed.copy(movedTo = at.place.toLatLon())
    }
    val standing = pins.filter { it.vehicle?.id == vehicle.id && it.removal == null }
    val wrong = (standing + listOfNotNull(last, left, there)).distinct().filter { it.id != placed.id }
    return wrong.map { it.copy(removal = removalOf(it, last, at, nowMillis)) } + placed.copy(
        removal = null, vehicle = vehicle.copy(isTracked = true), isSet = true, saidMillis = nowMillis,
        keptMillis = left?.takenMillis ?: placed.takenMillis ?: placed.keptMillis,
    )
}

/** Whether [pin] is there, or only the app thought that a trip took it. */
private fun canStillStand(pin: ParkPin): Boolean =
    pin.removal == null ||
        (pin.trackedVehicle == null && pin.vehicle?.isFormer != true && pin.stood && pin.removal.by == PinRemoval.By.TRIP)

private fun StandsAt.isAt(other: ParkPin, nearMeters: Double): Boolean =
    other.id == pin?.id || (!isFound && other.isWithin(nearMeters, place))

/** A backup knows a pin by its transport, time and place, so a new one where one has been before is a little later. */
internal fun newPin(pins: List<ParkPin>, vehicle: Vehicle, at: StandsAt, nowMillis: Long): ParkPin {
    val taken = pins.filter { it.transport == vehicle.transport }.map { it.timeMillis }.toSet()
    val timeMillis = generateSequence(at.timeMillis) { it + 1 }.first { it !in taken }
    val place = at.place
    return ParkPin(
        0, timeMillis, place.latitude, place.longitude, vehicle.transport, nowMillis, note = at.note, accuracyMeters = place.accuracyMeters,
    )
}

/** The pin that a trip took which was with another vehicle, now that this one is not at its [last] pin; null if there is none. */
private fun leftWrongly(pins: List<ParkPin>, last: ParkPin, at: StandsAt): ParkPin? = when {
    last.takenMillis != null -> last
    wasThereUntil(at, last) || last.isSet -> null
    else -> pins.filter { pin -> pin.vehicle?.id == last.vehicle?.id && pin.takenMillis.let { it != null && it <= last.timeMillis } }
        .maxByOrNull { it.takenMillis ?: 0 }
}

/** Whether the vehicle was at [pin] until it left for the later place that the app found, where the user now says it stands. */
private fun wasThereUntil(at: StandsAt, pin: ParkPin): Boolean = at.isFound && at.timeMillis > pin.timeMillis

/** The vehicle was at its [last] pin until it left it; or else the [wrong] pin was no parking of it. */
private fun removalOf(wrong: ParkPin, last: ParkPin?, at: StandsAt, nowMillis: Long): PinRemoval {
    val leftMillis = wrong.takenMillis
    return when {
        leftMillis != null -> PinRemoval(leftMillis, PinRemoval.By.CORRECTION)
        wrong == last && wasThereUntil(at, wrong) -> PinRemoval(maxOf(at.timeMillis - 1, wrong.timeMillis + 1), PinRemoval.By.CORRECTION)
        else -> PinRemoval(nowMillis, PinRemoval.By.USER)
    }
}

/**
 * The [pins] that change as the user removes the vehicle with [vehicleId]: it leaves from wherever it stands. That a trip took it from
 * somewhere is final too, or it would be back there when that turns out to be no trip.
 */
fun pinsWithout(pins: List<ParkPin>, vehicleId: Long, nowMillis: Long): List<ParkPin> =
    pins.filter { it.vehicle?.id == vehicleId }.mapNotNull { pin ->
        when (pin.removal?.by) {
            null -> PinRemoval(maxOf(nowMillis, pin.timeMillis + 1), PinRemoval.By.CORRECTION)
                .let { pin.copy(removal = it, keptMillis = null, saidMillis = null) }
            PinRemoval.By.TRIP -> pin.copy(removal = pin.removal.copy(by = PinRemoval.By.CORRECTION))
            PinRemoval.By.USER, PinRemoval.By.CORRECTION -> null
        }
    }
