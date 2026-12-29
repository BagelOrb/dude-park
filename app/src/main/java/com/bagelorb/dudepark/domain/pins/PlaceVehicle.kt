package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.LatLon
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

/** The last place where the vehicle with [vehicleId] stood, as far as the [pins] tell: its only place, if it is still there. */
fun lastPinOf(pins: List<ParkPin>, vehicleId: Long): ParkPin? =
    pins.filter { it.vehicle?.id == vehicleId && it.stood }.maxWithOrNull(compareBy({ it.timeMillis }, { it.id }))

/**
 * The [pins] that change, as they are after the user said that [vehicle] stands [at] a place, which makes it their own. It gets the pin
 * that is there, or a new one, whose id is 0, and no longer stands where the app had it. Said while it was under way, the trip
 * that took it was with another vehicle; pointed out within [nearMeters] of where it had left from, it simply never left.
 */
fun placeVehicle(pins: List<ParkPin>, vehicle: Vehicle, at: StandsAt, nearMeters: Double, nowMillis: Long): List<ParkPin> {
    val own = vehicle.copy(isOwn = true)
    val last = lastPinOf(pins, vehicle.id)
    val leftMillis = last?.takenMillis
    fun ParkPin.saidToStand() = copy(vehicle = own, isSet = true, saidMillis = nowMillis, keptMillis = leftMillis ?: keptMillis)
    if (last != null && leftMillis != null) {
        if (last.id == at.pin?.id) return listOf(last.copy(removal = null).saidToStand())
        val isMoved = !at.isFound && last.isWithin(nearMeters, at.place)
        if (isMoved) return listOf(last.copy(removal = null, movedTo = LatLon(at.place.latitude, at.place.longitude)).saidToStand())
    }
    val there = at.pin?.takeIf { it.removal == null }
    val claimed = there?.takeIf { it.transport == vehicle.transport }
    val placed = claimed ?: ParkPin(0, at.timeMillis, at.place.latitude, at.place.longitude, vehicle.transport, nowMillis, note = at.note)
    val standing = pins.filter { it.vehicle?.id == vehicle.id && it.removal == null }
    val wrong = (standing + listOfNotNull(last, there)).distinct().filter { it.id != claimed?.id }
    return wrong.map { it.copy(removal = removalOf(it, last, at, nowMillis)) } + placed.saidToStand()
}

/** The vehicle was at its [last] pin until it left for a later place that the app found; or else the [wrong] pin was no parking of it. */
private fun removalOf(wrong: ParkPin, last: ParkPin?, at: StandsAt, nowMillis: Long): PinRemoval {
    val leftMillis = wrong.takenMillis
    return when {
        leftMillis != null -> PinRemoval(leftMillis, PinRemoval.By.CORRECTION)
        wrong == last && at.isFound && at.timeMillis > wrong.timeMillis ->
            PinRemoval(maxOf(at.timeMillis - 1, wrong.timeMillis + 1), PinRemoval.By.CORRECTION)
        else -> PinRemoval(nowMillis, PinRemoval.By.USER)
    }
}
