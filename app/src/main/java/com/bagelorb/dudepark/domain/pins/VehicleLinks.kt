package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle

/** The pins with [pinIds] are of [vehicle], which is still to be stored when its id is 0. */
data class VehicleLink(val vehicle: Vehicle, val pinIds: Set<Long>)

/**
 * The vehicles of those [pins] that have none yet: that of the pins which trips connect them with, or else a new one that nothing is
 * [known][Vehicle.isKnown] about. So what the user says about one parking later is said about all of them. A pin keeps the vehicle it
 * has; one between two vehicles goes with the earlier. [vehicles] are all there are, [reachMeters] is how far a trip looks for its pin.
 */
fun vehicleLinks(pins: List<ParkPin>, vehicles: List<Vehicle>, reachMeters: Double): List<VehicleLink> =
    Transport.entries.flatMap { transport ->
        val taken = vehicles.filter { it.transport == transport }.mapTo(mutableSetOf()) { it.createdMillis }
        groupsOf(pins.filter { it.transport == transport }, reachMeters).map { group ->
            // As old as its first pin; a restore knows a vehicle by that moment, so no two have the same.
            val vehicle = group.vehicle
                ?: Vehicle(0, transport, generateSequence(group.pins.minOf { it.timeMillis }) { it + 1 }.first(taken::add), isKnown = false)
            VehicleLink(vehicle, group.pins.filter { it.vehicle == null }.map { it.id }.toSet())
        }
    }

private class Group(val pins: List<ParkPin>, val vehicle: Vehicle?)

/** The groups of [pins] of one transport that are of the same vehicle, but only those with a pin that has none yet. */
private fun groupsOf(pins: List<ParkPin>, reachMeters: Double): List<Group> {
    val firstWithout = pins.filter { it.vehicle == null }.minOfOrNull { it.timeMillis } ?: return emptyList()
    val chain = PinChain(pins, reachMeters)
    val groups = pins.associateTo(mutableMapOf()) { it.id to Group(listOf(it), it.vehicle) }
    val connected = pins.filter { it.timeMillis >= firstWithout }.sortedWith(compareBy({ it.timeMillis }, { it.id }))
        .flatMap { pin -> (listOfNotNull(chain.takenByTripTo(pin)) + chain.replacedBy(pin)).map { it to pin } }
    for ((earlier, pin) in connected) {
        val one = groups.getValue(earlier.id)
        val other = groups.getValue(pin.id)
        if (one === other || (one.vehicle != null && other.vehicle != null)) continue
        val both = Group(one.pins + other.pins, one.vehicle ?: other.vehicle)
        both.pins.forEach { groups[it.id] = both }
    }
    return groups.values.distinct().filter { group -> group.pins.any { it.vehicle == null } }
}
