package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.pins.swapOptions
import com.bagelorb.dudepark.domain.pins.swapVehicle
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What a swap changed, enough to take it back: the pins [before] and [after] it, the vehicles it [made], and the ids of all pins then. */
data class SwapUndo(val before: List<ParkPin>, val after: List<ParkPin>, val made: List<Vehicle>, val known: Set<Long>)

/**
 * What the user says about the car or bicycle at a park pin, stored in [vehicles] and [parkPins]. All parkings of a vehicle point to
 * the one that is stored, so a change is one change of that. [afterEdit] is told about every change, so it can back the database up.
 */
class VehicleActions(
    private val vehicles: VehicleRepository,
    private val parkPins: ParkPinRepository,
    /** Within how many metres a trip looks for its pin. */
    private val reachMeters: () -> Double,
    private val clock: Clock,
    private val afterEdit: () -> Unit,
) {
    /** One at a time, or of two quick changes one would be lost. */
    private val editing = Mutex()

    /** Changes the vehicle at the pin with [pinId], wherever else it stands or stood too; does nothing when that pin is gone. */
    suspend fun edit(pinId: Long, change: (Vehicle) -> Vehicle) = editing.withLock {
        parkPins.linkVehicles(reachMeters()) // the pin can be there only just
        val pin = parkPins.observeAll().first().firstOrNull { it.id == pinId } ?: return@withLock
        val vehicle = pin.vehicle ?: return@withLock
        val changed = change(vehicle)
        if (changed != vehicle && vehicles.update(changed.copy(isKnown = true))) afterEdit()
    }

    /** What the pin can be of instead, as things are now. */
    fun swapOptions(pinId: Long): Flow<List<SwapOption>> = combine(parkPins.observeAll(), vehicles.observeAll()) { pins, all ->
        pins.firstOrNull { it.id == pinId }?.let { swapOptions(pins, all, it) }.orEmpty()
    }.distinctUntilChanged()

    /** The pin is of [option]: see [swapVehicle]. Returns how to take it back, or null when it is no longer an option. */
    suspend fun swap(pinId: Long, option: SwapOption): SwapUndo? = editing.withLock {
        parkPins.linkVehicles(reachMeters()) // or undoing it couldn't tell which pins were linked by it
        val pins = parkPins.observeAll().first()
        val pin = pins.firstOrNull { it.id == pinId } ?: return@withLock null
        val stored = vehicles.observeAll().first()
        val current = swapOptions(pins, stored, pin).firstOrNull { isSame(it, option) } ?: return@withLock null
        val changed = swapVehicle(pins, pin, current, reachMeters(), clock.millis())
        val ids = changed.map { it.id }
        val known = pins.map { it.id }.toSet()
        val before = pins.filter { it.id in ids }
        val after = parkPins.replace(before, changed, known) ?: return@withLock null
        afterEdit()
        val made = after.mapNotNull { it.vehicle }.distinct().filter { vehicle -> stored.none { it.id == vehicle.id } }
        SwapUndo(before, after, made, known)
    }

    /** Whether they are the same choice, also when the vehicle has been linked or named since. */
    private fun isSame(one: SwapOption, other: SwapOption): Boolean = when (one) {
        is SwapOption.Other -> other is SwapOption.Other && one.pin.id == other.pin.id && one.isUnderWay == other.isUnderWay
        is SwapOption.Known -> other is SwapOption.Known && one.vehicle.id == other.vehicle.id
        SwapOption.New -> other == SwapOption.New
    }

    /** False when nothing was put back, as a trip or the user has changed one of the pins since, or a trip has left another one. */
    suspend fun undo(undo: SwapUndo): Boolean = editing.withLock {
        parkPins.replace(undo.after, undo.before, undo.known) ?: return@withLock false
        // One that has got a name or a look by now is worth keeping.
        val unused = vehicles.observeAll().first().filter { it in undo.made }
        unused.forEach { vehicles.delete(it.id) }
        afterEdit()
        true
    }
}
