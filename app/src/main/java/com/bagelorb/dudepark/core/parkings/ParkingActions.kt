package com.bagelorb.dudepark.core.parkings

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingPhotoRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.vehicles.PinsUndo
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.parkings.Parking
import com.bagelorb.dudepark.domain.parkings.ParkingSource
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.StandsAt
import kotlinx.coroutines.flow.first

/** What a correction or a removal changed, enough to take it back: the pins that say where a vehicle stands. */
data class ParkingUndo(val placed: PinsUndo) {
    /** The pin where the vehicle stands now; there is none after a removal. */
    val placedPin: Long get() = placed.after.last().id
}

/**
 * What the user says about where a vehicle is parked, which makes it a tracked one; one with id 0 is new. Each returns how to take it back,
 * or null when nothing could be changed.
 */
interface ParkingActions {
    /** [vehicle] stands at [place] since [timeMillis], and nowhere else. */
    suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): ParkingUndo?

    /** [vehicle] stands at [parking], one that the app has already, and nowhere else. */
    suspend fun confirm(vehicle: Vehicle, parking: Parking): ParkingUndo?

    /** False when something has changed since, so that nothing was put back. */
    suspend fun undo(undo: ParkingUndo): Boolean
}

/**
 * [ParkingActions] on my own data. Where a vehicle stands is stored by [vehicles] as a park pin that was set by hand, so that the next trip
 * can take it. A parking mark, which can be from an earlier version or from the raw data, stays as it is. [afterEdit] is told about every
 * change, so it can back the database up.
 */
class StoredParkingActions(
    private val vehicles: VehicleActions,
    private val parkPins: ParkPinRepository,
    private val photos: ParkingPhotoRepository,
    private val afterEdit: () -> Unit,
) : ParkingActions {
    override suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): ParkingUndo? =
        vehicles.place(vehicle, StandsAt(timeMillis, place))?.let { ParkingUndo(it) }

    override suspend fun confirm(vehicle: Vehicle, parking: Parking): ParkingUndo? {
        val pin = (parking.source as? ParkingSource.Pin)?.let { source -> parkPins.observeAll().first().firstOrNull { it.id == source.id } }
        val at = StandsAt(parking.timeMillis, parking.place, pin, isFound = true, parking.note)
        val undo = ParkingUndo(vehicles.place(vehicle, at) ?: return null)
        // A new pin there is about the same parking.
        val made = undo.placedPin.takeIf { id -> undo.placed.before.none { it.id == id } }
        if (made != null) photographed(parking.source)?.let { photos.copy(it, Photographed.Pin(made)) }
        return undo
    }

    override suspend fun undo(undo: ParkingUndo): Boolean {
        if (!vehicles.undo(undo.placed)) return false
        val made = undo.placed.after.map { it.id } - undo.placed.before.map { it.id }.toSet()
        made.forEach { photos.set(Photographed.Pin(it), null) }
        afterEdit()
        return true
    }
}
