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

/** What a correction or a removal changed, enough to take it back. */
sealed interface ParkingUndo {
    /** The vehicle that is no longer tracked, if that is what it was. */
    val removed: Vehicle? get() = (this as? Removed)?.pins?.removed

    /** The [pins] that say where a vehicle stands. */
    data class Placed(val pins: PinsUndo) : ParkingUndo {
        /** The pin where the vehicle stands now. */
        val placedPin: Long get() = pins.after.last().id
    }

    /** The [pins] of a vehicle that is no longer tracked. */
    data class Removed(val pins: PinsUndo) : ParkingUndo

    /** A parking mark that was moved, as it was [before]. */
    data class Moved(val before: Parking) : ParkingUndo
}

/**
 * What the user says about where a vehicle is parked, which makes it a tracked one; one with id 0 is new. Each returns how to take it back,
 * or null when nothing could be changed.
 */
interface ParkingActions {
    /** [vehicle] stands at [place] since [timeMillis], and nowhere else. */
    suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): ParkingUndo.Placed?

    /** [vehicle] stands at [parking], one that the app has already, and nowhere else. */
    suspend fun confirm(vehicle: Vehicle, parking: Parking): ParkingUndo.Placed?

    /** [parking] stays what it is, but was exactly at [place]. */
    suspend fun move(parking: Parking, place: Place): ParkingUndo?

    /** False when something has changed since, so that nothing was put back. */
    suspend fun undo(undo: ParkingUndo): Boolean
}

/**
 * [ParkingActions] on my own data. Where a vehicle stands is stored by [vehicles] as a park pin that was set by hand, so that the next trip
 * can take it. A parking mark, which can be from an earlier version or from the raw data, stays as it is then; only moving, which [details]
 * does, is about the mark itself. [afterEdit] is told about every other change, so it can back the database up.
 */
class StoredParkingActions(
    private val vehicles: VehicleActions,
    private val parkPins: ParkPinRepository,
    private val photos: ParkingPhotoRepository,
    private val details: ParkingDetails,
    private val afterEdit: () -> Unit,
) : ParkingActions {
    override suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): ParkingUndo.Placed? =
        vehicles.place(vehicle, StandsAt(timeMillis, place))?.let { ParkingUndo.Placed(it) }

    override suspend fun confirm(vehicle: Vehicle, parking: Parking): ParkingUndo.Placed? {
        val pin = (parking.source as? ParkingSource.Pin)?.let { source -> parkPins.observeAll().first().firstOrNull { it.id == source.id } }
        val at = StandsAt(parking.timeMillis, parking.place, pin, isFound = true, parking.note)
        val undo = ParkingUndo.Placed(vehicles.place(vehicle, at) ?: return null)
        // A new pin there is about the same parking.
        val made = undo.placedPin.takeIf { id -> undo.pins.before.none { it.id == id } }
        if (made != null) photographed(parking.source)?.let { photos.copy(it, Photographed.Pin(made)) }
        return undo
    }

    override suspend fun move(parking: Parking, place: Place): ParkingUndo? {
        val source = parking.source
        if (source is ParkingSource.Pin) {
            return vehicles.undoably(source.id) { details.move(parking, place) }?.let { ParkingUndo.Placed(it) }
        }
        return if (details.move(parking, place)) ParkingUndo.Moved(parking) else null
    }

    override suspend fun undo(undo: ParkingUndo): Boolean = when (undo) {
        is ParkingUndo.Placed -> takeBack(undo.pins)
        is ParkingUndo.Removed -> takeBack(undo.pins)
        is ParkingUndo.Moved -> details.move(undo.before, undo.before.place)
    }

    private suspend fun takeBack(pins: PinsUndo): Boolean {
        if (!vehicles.undo(pins)) return false
        val made = pins.after.map { it.id } - pins.before.map { it.id }.toSet()
        made.forEach { photos.set(Photographed.Pin(it), null) }
        afterEdit()
        return true
    }
}
