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
 * that the app had thought it was is back where the trip took it from. Nothing changes for a trip that goes on, or that was with
 * [vehicle] already.
 */
fun assignTrip(pins: List<ParkPin>, trip: Trip, vehicle: Vehicle?, rules: ParkPinRules, nowMillis: Long): List<ParkPin> {
    if (!trip.ended || (vehicle != null && vehicle.transport != trip.transport)) return emptyList()
    val own = pins.filter { it.transport == trip.transport }
    val end = pinOfTrip(own, trip, rules)
    val isSame = if (vehicle == null) end?.trackedVehicle == null && end?.vehicle?.isFormer != true else end?.vehicle?.id == vehicle.id
    if (isSame) return emptyList()
    return TripAssignment(own, trip, end, rules, nowMillis).to(vehicle)
}

private class TripAssignment(
    private val pins: List<ParkPin>,
    private val trip: Trip,
    private val end: ParkPin?,
    private val rules: ParkPinRules,
    private val nowMillis: Long,
) {
    private val swap = VehicleSwap(pins, rules.reachMeters, nowMillis)

    fun to(vehicle: Vehicle?): List<ParkPin> {
        // With null as its vehicle the pin would be linked to the same one again.
        val driven = vehicle?.copy(isTracked = true) ?: Vehicle(MADE_FOR_NONE, trip.transport, nowMillis, isTracked = false)
        val wronglyTaken = wronglyTaken()
        val rest = pins.filter { it != end && it != wronglyTaken }
        val (before, after) = rest.filter { it.vehicle?.id == driven.id && it.stood }.partition(::isLeftByTrip)
        val at = StandsAt(trip.endMillis, trip.end, isFound = true)
        val arrived = (end ?: newPin(pins, driven, at, nowMillis).copy(isSet = true)).copy(vehicle = driven)
        val leftMillis = after.minOfOrNull { it.timeMillis - 1 }
        val placed = if (arrived.removal == null && leftMillis != null) {
            arrived.copy(removal = PinRemoval(maxOf(leftMillis, arrived.timeMillis + 1), PinRemoval.By.CORRECTION), saidMillis = null)
        } else {
            arrived
        }
        val taken = before.filter { it.removal == null }.map { swap.take(it, trip.startMillis) }
        // What went as the trip arrived there stays gone, though it went as another vehicle's.
        val replaced = rest.filter { end?.replaced(it) == true && it.removal?.by == PinRemoval.By.TRIP }
            .map { it.copy(removal = it.removal?.copy(by = PinRemoval.By.CORRECTION)) }
        return listOf(placed) + listOfNotNull(wronglyTaken?.let { swap.giveBack(it, checkNotNull(end)) }) + taken + replaced
    }

    /** The pin that the trip took of the tracked vehicle it turns out not to be; null when that was somewhere else later. */
    private fun wronglyTaken(): ParkPin? {
        val thought = end?.trackedVehicle ?: return null
        val took = PinChain(pins, rules.reachMeters).tripsTo(end).firstOrNull()?.takeIf { it.vehicle?.id == thought.id } ?: return null
        return took.takeIf { lastPinOf(pins - end, thought.id) == took }
    }

    /** Whether the vehicle can have left from [pin] with the trip: not when the user saw it there later, unless they take that back now. */
    private fun isLeftByTrip(pin: ParkPin): Boolean {
        val isKept = pin.keptMillis?.let { Math.abs(it - trip.startMillis) < rules.minStop.toMillis() } == true
        return isKept || pin.seenMillis <= trip.endMillis
    }
}

/** Tells a vehicle that is still to be stored from the stored ones. */
private const val MADE_FOR_NONE = -1L
