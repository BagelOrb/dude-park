package com.bagelorb.dudepark.core.vehicles

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.model.isGuess
import com.bagelorb.dudepark.domain.pins.ParkPinRules
import com.bagelorb.dudepark.domain.pins.StandsAt
import com.bagelorb.dudepark.domain.pins.SwapOption
import com.bagelorb.dudepark.domain.pins.Trip
import com.bagelorb.dudepark.domain.pins.assignTrip
import com.bagelorb.dudepark.domain.pins.lastPinOf
import com.bagelorb.dudepark.domain.pins.pinsWithout
import com.bagelorb.dudepark.domain.pins.placeVehicle
import com.bagelorb.dudepark.domain.pins.swapOptions
import com.bagelorb.dudepark.domain.pins.swapVehicle
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the user's word changed, enough to take it back: pins [before] and [after], the vehicles [made], the ids of all pins then, and the
 * vehicle that was [removed], which may have no pin that changed.
 */
data class PinsUndo(
    val before: List<ParkPin>,
    val after: List<ParkPin>,
    val made: List<Vehicle>,
    val known: Set<Long>,
    val removed: Vehicle? = null,
)

/**
 * What the user says about the vehicle at a park pin, stored in [vehicles] and [parkPins]. All parkings of a vehicle point to
 * the one that is stored, so a change is one change of that. [afterEdit] is told about every change, so it can back the database up.
 */
class VehicleActions(
    private val vehicles: VehicleRepository,
    private val parkPins: ParkPinRepository,
    private val rules: () -> ParkPinRules,
    private val clock: Clock,
    private val afterEdit: () -> Unit,
) {
    /** One at a time, or of two quick changes one would be lost. */
    private val editing = Mutex()

    /** The tracked vehicles, also one without any parking. */
    val tracked: Flow<List<Vehicle>> = vehicles.observeAll().map { all -> all.filter { it.isTracked } }.distinctUntilChanged()

    /** Those the user has ever told the app about, the removed ones among them. */
    val known: Flow<List<Vehicle>> = vehicles.observeAll().map { all -> all.filterNot { it.isGuess } }.distinctUntilChanged()

    /**
     * Changes the vehicle at the pin with [pinId], wherever else it stands or stood too; does nothing when that pin is gone or the vehicle
     * was removed.
     */
    suspend fun edit(pinId: Long, change: (Vehicle) -> Vehicle) = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters) // the pin can be there only just
        val pin = parkPins.observeAll().first().firstOrNull { it.id == pinId } ?: return@withLock
        val vehicle = pin.vehicle?.takeUnless { it.isFormer } ?: return@withLock
        val changed = change(vehicle)
        if (changed == vehicle) return@withLock
        parkPins.claim(pinId)
        if (vehicles.update(changed.copy(isTracked = true))) afterEdit()
    }

    /** What the pin can be of instead, as things are now. */
    fun swapOptions(pinId: Long): Flow<List<SwapOption>> = combine(parkPins.observeAll(), vehicles.observeAll()) { pins, all ->
        pins.firstOrNull { it.id == pinId }?.let { swapOptions(pins, all, it) }.orEmpty()
    }.distinctUntilChanged()

    /**
     * [vehicle], a new one when its id is 0, stands [at] a place: see [placeVehicle]. Returns how to take it back, or null when the pins
     * have changed meanwhile.
     */
    suspend fun place(vehicle: Vehicle, at: StandsAt): PinsUndo? = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters)
        val pins = parkPins.observeAll().first()
        val stored = vehicles.observeAll().first()
        val current = if (vehicle.id == 0L) vehicle.copy(id = NEW) else stored.firstOrNull { it.id == vehicle.id } ?: return@withLock null
        val there = at.copy(pin = pins.firstOrNull { it.id == at.pin?.id })
        store(pins, stored, placeVehicle(pins, current, there, rules().nearMeters, clock.millis()))
    }

    /**
     * The vehicle with [vehicleId] is no longer tracked and leaves from where it stands. Its parkings stay in the history, with its
     * name, look and number plate. Returns how to take it back, or null when the pins have changed meanwhile or there is no such vehicle.
     */
    suspend fun remove(vehicleId: Long): PinsUndo? = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters)
        val pins = parkPins.observeAll().first()
        val vehicle = vehicles.observeAll().first().firstOrNull { it.id == vehicleId && it.isTracked } ?: return@withLock null
        val gone = pinsWithout(pins, vehicleId, clock.millis())
        val before = pins.filter { pin -> gone.any { it.id == pin.id } }
        val known = pins.map { it.id }.toSet()
        val after = parkPins.replace(before, gone, known) ?: return@withLock null
        vehicles.update(vehicle.copy(isTracked = false))
        afterEdit()
        PinsUndo(before, after, made = emptyList(), known, removed = vehicle)
    }

    /** The pin is of [option]: see [swapVehicle]. Returns how to take it back, or null when it is no longer an option. */
    suspend fun swap(pinId: Long, option: SwapOption): PinsUndo? = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters) // or undoing it couldn't tell which pins were linked by it
        val pins = parkPins.observeAll().first()
        val pin = pins.firstOrNull { it.id == pinId } ?: return@withLock null
        val stored = vehicles.observeAll().first()
        val current = swapOptions(pins, stored, pin).firstOrNull { isSame(it, option) } ?: return@withLock null
        store(pins, stored, swapVehicle(pins, pin, current, rules(), clock.millis()))
    }

    /**
     * The [trip] was with [vehicle], or with none that is tracked: see [assignTrip]. Returns how to take it back, or null when nothing
     * changed.
     */
    suspend fun assign(trip: Trip, vehicle: Vehicle?): PinsUndo? = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters)
        val pins = parkPins.observeAll().first()
        val stored = vehicles.observeAll().first()
        val current = vehicle?.let { wanted -> stored.firstOrNull { it.id == wanted.id && it.isTracked } ?: return@withLock null }
        val changed = assignTrip(pins, trip, current, rules(), clock.millis())
        if (changed.isEmpty()) null else store(pins, stored, changed)
    }

    /**
     * Does [change] to the pin with [pinId], such as moving it, which can make its vehicle a tracked one. Returns how to take both back, or
     * null when it did nothing.
     */
    suspend fun undoably(pinId: Long, change: suspend () -> Boolean): PinsUndo? = editing.withLock {
        parkPins.linkVehicles(rules().reachMeters) // or its vehicle before would be none
        val pins = parkPins.observeAll().first()
        if (!change()) return@withLock null
        val after = parkPins.observeAll().first().filter { it.id == pinId }
        PinsUndo(pins.filter { it.id == pinId }, after, made = emptyList(), known = pins.map { it.id }.toSet())
    }

    private suspend fun store(pins: List<ParkPin>, stored: List<Vehicle>, changed: List<ParkPin>): PinsUndo? {
        val ids = changed.map { it.id }
        val known = pins.map { it.id }.toSet()
        val before = pins.filter { it.id in ids }
        val after = parkPins.replace(before, changed, known) ?: return null
        forgetWithoutPlace(before.mapNotNull { it.trackedVehicle }.distinct(), pins.filter { it.id !in ids } + after)
        afterEdit()
        val made = after.mapNotNull { it.vehicle }.distinct().filter { vehicle -> stored.none { it.id == vehicle.id } }
        return PinsUndo(before, after, made, known + after.map { it.id })
    }

    /** Those of [changed] that are left without a place, and that nothing tells apart, are no longer tracked; undoing tracks them again. */
    private suspend fun forgetWithoutPlace(changed: List<Vehicle>, pins: List<ParkPin>) = changed
        .map { it.copy(isTracked = false) }
        .filter { !it.isFormer && lastPinOf(pins, it.id) == null }
        .forEach { vehicles.update(it) }

    /** Whether they are the same choice, also when the vehicle has been linked or named since. */
    private fun isSame(one: SwapOption, other: SwapOption): Boolean = when (one) {
        is SwapOption.Other -> other is SwapOption.Other && one.pin.id == other.pin.id && one.isUnderWay == other.isUnderWay
        is SwapOption.Unparked -> other is SwapOption.Unparked && one.vehicle.id == other.vehicle.id
        SwapOption.New -> one == other
    }

    /** False when nothing was put back, as a trip or the user has changed one of the pins since, or a trip has left another one. */
    suspend fun undo(undo: PinsUndo): Boolean = editing.withLock {
        parkPins.replace(undo.after, undo.before, undo.known) ?: return@withLock false
        // One that has got a name, a look or a number plate by now is worth keeping.
        val unused = vehicles.observeAll().first().filter { it in undo.made }
        unused.forEach { vehicles.delete(it.id) }
        vehicles.observeAll().first().firstOrNull { it.id == undo.removed?.id }?.let { vehicles.update(it.copy(isTracked = true)) }
        afterEdit()
        true
    }

    private companion object {
        /** Tells a vehicle that is still to be stored from the stored ones. */
        const val NEW = -1L
    }
}
