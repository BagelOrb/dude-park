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
 * that the app had thought it was is back where the trip took it from, whatever order trips are put right in. Nothing changes for a trip
 * that goes on, or that was with [vehicle] already.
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
    private val chain = PinChain(pins, rules.reachMeters)
    private val swap = VehicleSwap(pins, rules.reachMeters, nowMillis)

    /** What the app had thought it was; null when that is nothing tracked. */
    private val thought = end?.trackedVehicle

    fun to(vehicle: Vehicle?): List<ParkPin> {
        // With null as its vehicle the pin would be linked to the same one again.
        val driven = vehicle?.copy(isTracked = true) ?: Vehicle(MADE_FOR_NONE, trip.transport, nowMillis, isTracked = false)
        val released = released()
        val rest = pins.filter { it != end && it.id != released?.id }
        val (before, after) = rest.filter { it.vehicle?.id == driven.id && it.stood }.partition(::isLeftByTrip)
        val nextMillis = after.minOfOrNull { it.timeMillis }
        val arrived = arrived(driven)
        val placed = if (arrived.removal == null && nextMillis != null) {
            arrived.copy(removal = untilSeenAt(nextMillis, arrived), saidMillis = null)
        } else {
            arrived
        }
        // Where it was thought to stay until it was seen elsewhere, it left with this trip.
        val taken = before.filter { pin -> pin.removal == null || isKept(pin) || nextMillis?.let { untilSeenAt(it, pin) } == pin.removal }
            .map { swap.take(it, trip.startMillis) }
        // What went as the trip arrived there stays gone, though it went as another vehicle's.
        val replaced = rest.filter { end?.replaced(it) == true && it.removal?.by == PinRemoval.By.TRIP }
            .map { it.copy(removal = it.removal?.copy(by = PinRemoval.By.CORRECTION)) }
        return listOf(placed) + listOfNotNull(released) + taken + replaced
    }

    /** The pin at the end of the trip as it is of [driven], without what only followed from where the wrong vehicle was. */
    private fun arrived(driven: Vehicle): ParkPin {
        if (end == null) {
            val at = StandsAt(trip.endMillis, trip.end, isFound = true)
            return newPin(pins, driven, at, nowMillis).copy(isSet = true, vehicle = driven)
        }
        val isUntilSeen = pins.any { it != end && isOfThought(it) && untilSeenAt(it.timeMillis, end) == end.removal }
        // The wrong vehicle was given back here, as the trip from here was with none that is tracked: that one left from here after all.
        val leftMillis = end.keptMillis?.takeIf { kept ->
            end.removal == null && !driven.isTracked && pins.any { it.trackedVehicle == null && it.stood && chain.isFirstSince(kept, it) }
        }
        return when {
            leftMillis != null -> swap.take(end, leftMillis)
            isUntilSeen -> end.copy(removal = null)
            else -> end
        }.copy(vehicle = driven)
    }

    /**
     * The place that the wrong vehicle did not leave with the trip, as it is then: it stands there, or did until it was seen somewhere
     * else later. The keeper no longer takes the trip for one that left from there.
     */
    private fun released(): ParkPin? {
        val arrived = end?.takeIf { thought != null } ?: return null
        val took = chain.tripsTo(arrived).firstOrNull()?.takeIf(::isOfThought)
        val stayed = took
            ?: pins.filter { isOfThought(it) && untilSeenAt(arrived.timeMillis, it) == it.removal }.maxByOrNull { it.timeMillis }
            ?: return null
        val back = swap.giveBack(stayed, arrived).let { if (took == null) it.copy(keptMillis = trip.startMillis) else it }
        val nextMillis = pins.filter { it != end && it != stayed && isOfThought(it) }.flatMap { listOf(it.timeMillis, it.seenMillis) }
            .filter { it > stayed.timeMillis }.minOrNull() ?: return back
        return back.copy(removal = untilSeenAt(nextMillis, stayed), saidMillis = null)
    }

    private fun isOfThought(pin: ParkPin): Boolean = thought != null && pin.vehicle?.id == thought.id && pin.stood

    /** How [pin] goes when no trip is known to have taken it, but its vehicle was seen somewhere else at [nextMillis]. */
    private fun untilSeenAt(nextMillis: Long, pin: ParkPin) =
        PinRemoval(maxOf(nextMillis - 1, pin.timeMillis + 1), PinRemoval.By.CORRECTION)

    /** Whether the vehicle can have left from [pin] with the trip: not when the user saw it there later, unless they take that back now. */
    private fun isLeftByTrip(pin: ParkPin): Boolean = isKept(pin) || pin.seenMillis <= trip.endMillis

    /** Whether the user said before that [pin] was not left with this trip. */
    private fun isKept(pin: ParkPin): Boolean =
        pin.keptMillis?.let { Math.abs(it - trip.startMillis) < rules.minStop.toMillis() } == true
}

/** Tells a vehicle that is still to be stored from the stored ones. */
private const val MADE_FOR_NONE = -1L
