package com.bagelorb.dudepark.domain.pins

import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Transport
import com.bagelorb.dudepark.core.model.Vehicle

/**
 * The pins with [pinIds], which were of none or of a vehicle that turns out to be the same, are of [vehicle]. That is still to
 * be stored when its id is 0.
 */
data class VehicleLink(val vehicle: Vehicle, val pinIds: Set<Long>)

/**
 * The vehicles of those [pins] that have none yet: that of the pins which trips connect them with, or else a new one that isn't
 * [tracked][Vehicle.isTracked] yet. So what the user says about one parking later is said about all of them. A pin keeps the tracked
 * vehicle it has; one between two goes with the earlier. Two others that such a pin connects are one. [vehicles] are all
 * there are, [reachMeters] is how far a trip looks for its pin.
 */
fun vehicleLinks(pins: List<ParkPin>, vehicles: List<Vehicle>, reachMeters: Double): List<VehicleLink> =
    Transport.entries.flatMap { transport ->
        val taken = vehicles.filter { it.transport == transport }.mapTo(mutableSetOf()) { it.createdMillis }
        groupsOf(pins.filter { it.transport == transport }, reachMeters).map { group ->
            // As old as its first pin; a restore knows a vehicle by that moment, so no two have the same.
            val vehicle = group.vehicle
                ?: generateSequence(group.pins.minOf { it.timeMillis }) { it + 1 }.first(taken::add)
                    .let { Vehicle(0, transport, createdMillis = it, isTracked = false) }
            VehicleLink(vehicle, group.pins.filter { it.vehicle?.id != group.vehicle?.id || it.vehicle == null }.map { it.id }.toSet())
        }
    }

private class Group(val pins: List<ParkPin>, val vehicle: Vehicle?) {
    /** Whether the user said that the trip of a pin was with none of the tracked vehicles; a restore forgets which one it was then. */
    private val isSaidToBeNone: Boolean get() = vehicle?.isTracked != true && pins.any { it.tripSaidMillis != null }

    fun canJoin(other: Group): Boolean =
        this !== other && !isSaidToBeNone && !other.isSaidToBeNone && vehicle?.isFormer != true && other.vehicle?.isFormer != true &&
            (vehicle == null || other.vehicle == null || (!vehicle.isTracked && !other.vehicle.isTracked))
}

/** The groups of [pins] of one transport that are of the same vehicle, but only those with a pin that has none yet. */
private fun groupsOf(pins: List<ParkPin>, reachMeters: Double): List<Group> {
    val firstWithout = pins.filter { it.vehicle == null }.minOfOrNull { it.timeMillis } ?: return emptyList()
    val chain = PinChain(pins, reachMeters)
    val groups = mutableMapOf<Long, Group>()
    pins.groupBy { it.vehicle?.id ?: -it.id }.values.map { Group(it, it.first().vehicle) }
        .forEach { group -> group.pins.forEach { groups[it.id] = group } }
    val connected = pins.filter { it.timeMillis >= firstWithout }.sortedWith(compareBy({ it.timeMillis }, { it.id }))
        .flatMap { pin -> chain.connectedBefore(pin).map { it to pin } }
    for ((earlier, pin) in connected) {
        val one = groups.getValue(earlier.id)
        val other = groups.getValue(pin.id)
        if (!one.canJoin(other)) continue
        val both = Group(one.pins + other.pins, one.vehicle ?: other.vehicle)
        both.pins.forEach { groups[it.id] = both }
    }
    return groups.values.distinct().filter { group -> group.pins.any { it.vehicle == null } }
}
