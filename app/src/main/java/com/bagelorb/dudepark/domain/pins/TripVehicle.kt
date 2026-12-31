package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle

/** The one of the [pins] that [trip] left at its end, which tells what it was with; null when it left none. */
fun pinOfTrip(pins: List<ParkPin>, trip: Trip, rules: ParkPinRules): ParkPin? =
    pins.filter { it.transport == trip.transport && it.stood && Math.abs(it.timeMillis - trip.endMillis) < rules.minStop.toMillis() }
        .minByOrNull { Math.abs(it.timeMillis - trip.endMillis) }

/**
 * The [pins] that change, as they are after the user said that [trip] was with [vehicle], or with none that is tracked when that is null.
 * The pin at its end becomes that of the vehicle, or a new one, whose id is 0. Only this trip is corrected: what a vehicle did later stays
 * as it was, so an old trip moves nothing that is parked now. Without anything later the vehicle stands where the trip ended, and the one
 * that the app had thought it was is back where it was before, whatever order trips are put right in. Nothing changes for a trip that goes
 * on, or that was with [vehicle] already.
 */
fun assignTrip(pins: List<ParkPin>, trip: Trip, vehicle: Vehicle?, rules: ParkPinRules, nowMillis: Long): List<ParkPin> {
    if (!trip.ended || (vehicle != null && vehicle.transport != trip.transport)) return emptyList()
    val own = pins.filter { it.transport == trip.transport }
    val end = pinOfTrip(own, trip, rules)
    val isSame = if (vehicle == null) end?.trackedVehicle == null && end?.vehicle?.isFormer != true else end?.vehicle?.id == vehicle.id
    if (isSame) return emptyList()
    // With null as its vehicle the pin would be linked to the same one again.
    val driven = vehicle?.copy(isTracked = true) ?: Vehicle(MADE_FOR_NONE, trip.transport, nowMillis, isTracked = false)
    val found = end ?: newPin(own, driven, StandsAt(trip.endMillis, trip.end, isFound = true), nowMillis).copy(isSet = true)
    val arrived = found.copy(vehicle = driven, tripSaidMillis = nowMillis)
    val row = VehicleRows(own.filter { it != end } + arrived, arrived, trip.startMillis)
    val vehicles = setOfNotNull(driven.id, end?.trackedVehicle?.id)
    val others = own.filter { it != end && (it.vehicle?.id in vehicles || row.isTakenByTrip(it)) }
    return listOf(row.settled(arrived)) + others.map(row::settled).filter { it !in others }
}

/**
 * The [pins] of one transport after the trip that began at [startMillis] turned out to have [arrived] at that one of them, with its
 * vehicle. A vehicle is at one place after the other, so when it left each of them follows from the next, and from the trips that the pins
 * show.
 */
private class VehicleRows(private val pins: List<ParkPin>, private val arrived: ParkPin, private val startMillis: Long) {
    /** [pin] as it went, or as it is still there. Nothing about it changes that has nothing to do with the trip. */
    fun settled(pin: ParkPin): ParkPin {
        if (!pin.stood) return pin
        val left = pin.takenMillis
        val next = nextMillis(pin)
        val removal = when {
            pin == arrived -> if (isLeftWithOwn(pin)) pin.removal else goneBy(pin, next)
            isBeforeArrival(pin, next) -> if (left != null && left <= startMillis && endOfTripAt(left) == arrived) {
                pin.removal
            } else {
                goneBy(pin, startMillis + 1)
            }
            left == null || endOfTripAt(left) == arrived -> goneBy(pin, next)
            else -> pin.removal
        }
        return if (removal == pin.removal) pin else pin.copy(removal = removal)
    }

    /** Whether the app had thought that the trip took [pin], of a tracked vehicle. */
    fun isTakenByTrip(pin: ParkPin): Boolean = pin.trackedVehicle != null && pin.takenMillis?.let(::endOfTripAt) == arrived

    private fun isSameVehicle(pin: ParkPin, other: ParkPin) = pin.vehicle?.id == other.vehicle?.id

    /** Whether the vehicle of [pin] was there until the trip took it along. */
    private fun isBeforeArrival(pin: ParkPin, nextMillis: Long?) = isSameVehicle(pin, arrived) && nextMillis == arrived.timeMillis

    /** Where the trip that began at [atMillis] ended; null while it is under way. */
    private fun endOfTripAt(atMillis: Long): ParkPin? =
        pins.filter { it.timeMillis >= atMillis && (it.stood || it.removal?.by == PinRemoval.By.USER) }.minByOrNull { it.timeMillis }

    /** When the vehicle of [pin] was seen somewhere else after it was there; null when that is its last place. */
    private fun nextMillis(pin: ParkPin): Long? {
        val vehicle = checkNotNull(pin.vehicle)
        if (!vehicle.isTracked) return endOfTripAt(pin.timeMillis + 1)?.takeIf { it.trackedVehicle == null }?.timeMillis
        if (lastPinOf(pins, vehicle.id) == pin) return null
        return pins.filter { it != pin && isSameVehicle(it, pin) && it.stood }.flatMap { listOf(it.timeMillis, it.seenMillis) }
            .filter { it > pin.timeMillis }.minOrNull()
    }

    /** Whether what took [pin] can have been its own vehicle: a trip that is under way, or one that ended at another pin of it. */
    private fun isLeftWithOwn(pin: ParkPin): Boolean {
        val left = pin.takenMillis ?: return false
        val end = endOfTripAt(left) ?: return true
        // Of what isn't known, any trip can have been, but not what only followed from where the wrong vehicle was.
        return if (pin.trackedVehicle == null) left != end.timeMillis - 1 else isSameVehicle(end, pin)
    }

    private fun goneBy(pin: ParkPin, millis: Long?): PinRemoval? =
        millis?.let { PinRemoval(maxOf(it - 1, pin.timeMillis + 1), PinRemoval.By.CORRECTION) }
}

/** Tells a vehicle that is still to be stored from the stored ones. */
private const val MADE_FOR_NONE = -1L
