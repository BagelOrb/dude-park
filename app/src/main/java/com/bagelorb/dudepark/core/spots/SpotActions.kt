package com.bagelorb.dudepark.core.spots

import com.bagelorb.dudepark.core.data.ParkPinRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.Photographed
import com.bagelorb.dudepark.core.data.SpotPhotoRepository
import com.bagelorb.dudepark.core.model.ParkingMark
import com.bagelorb.dudepark.core.model.TimeWindow
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.core.vehicles.PinsUndo
import com.bagelorb.dudepark.core.vehicles.VehicleActions
import com.bagelorb.dudepark.domain.pins.Place
import com.bagelorb.dudepark.domain.pins.StandsAt
import com.bagelorb.dudepark.domain.spots.ParkingSpot
import com.bagelorb.dudepark.domain.spots.SpotSource
import kotlinx.coroutines.flow.first

/** What a correction changed, enough to take it back: the pins that say where a vehicle stands, the pin it removed, the mark it deleted. */
data class SpotUndo(val placed: PinsUndo? = null, val removedPin: Long? = null, val deletedMark: ParkingMark? = null) {
    /** The pin where the vehicle stands now, if one was said to. */
    val placedPin: Long? get() = placed?.after?.last()?.id
}

/**
 * What the user says about where a vehicle is parked, which makes it a tracked one; one with id 0 is new. Each returns how to take it back,
 * or null when nothing could be changed.
 */
interface SpotActions {
    /** [vehicle] stands at [place] since [timeMillis], and nowhere else. */
    suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): SpotUndo?

    /** [vehicle] stands at [spot], one that the app has already, and nowhere else. */
    suspend fun confirm(vehicle: Vehicle, spot: ParkingSpot): SpotUndo?

    /** Nothing is parked at [spot]. */
    suspend fun remove(spot: ParkingSpot): SpotUndo?

    /** False when something has changed since, so that nothing was put back. */
    suspend fun undo(undo: SpotUndo): Boolean
}

/**
 * [SpotActions] on my own data. Where a vehicle stands is stored by [vehicles] as a park pin that was set by hand, so that the next trip
 * can take it. A parking mark, which can be from an earlier version or from the raw data, stays as it is. [afterEdit] is told about every
 * change, so it can back the database up.
 */
class StoredSpotActions(
    private val vehicles: VehicleActions,
    private val parkingMarks: ParkingMarkRepository,
    private val parkPins: ParkPinRepository,
    private val photos: SpotPhotoRepository,
    private val afterEdit: () -> Unit,
) : SpotActions {
    override suspend fun parkedAt(vehicle: Vehicle, place: Place, timeMillis: Long): SpotUndo? =
        vehicles.place(vehicle, StandsAt(timeMillis, place))?.let { SpotUndo(it) }

    override suspend fun confirm(vehicle: Vehicle, spot: ParkingSpot): SpotUndo? {
        val pin = (spot.source as? SpotSource.Pin)?.let { source -> parkPins.observeAll().first().firstOrNull { it.id == source.id } }
        val at = StandsAt(spot.timeMillis, spot.place, pin, isFound = true, spot.note)
        val undo = SpotUndo(vehicles.place(vehicle, at) ?: return null)
        // A new pin there is about the same parking.
        val made = undo.placedPin?.takeIf { id -> undo.placed?.before.orEmpty().none { it.id == id } }
        if (made != null) photographed(spot.source)?.let { photos.copy(it, Photographed.Pin(made)) }
        return undo
    }

    override suspend fun remove(spot: ParkingSpot): SpotUndo? {
        val undo = when (val source = spot.source) {
            is SpotSource.Pin -> SpotUndo(removedPin = source.id).takeIf { parkPins.remove(source.id) }
            is SpotSource.Mark -> stored(source)?.takeIf { parkingMarks.delete(it.id) }?.let { SpotUndo(deletedMark = it) }
            is SpotSource.RideEnd -> null
        }
        if (undo != null) afterEdit()
        return undo
    }

    private suspend fun stored(source: SpotSource.Mark): ParkingMark? =
        parkingMarks.observeBetween(TimeWindow(null, null)).first().firstOrNull { it.id == source.id }

    override suspend fun undo(undo: SpotUndo): Boolean {
        if (undo.placed != null) {
            if (!vehicles.undo(undo.placed)) return false
            val made = undo.placed.after.map { it.id } - undo.placed.before.map { it.id }.toSet()
            made.forEach { photos.set(Photographed.Pin(it), null) }
        }
        undo.removedPin?.let { parkPins.putBack(it) }
        undo.deletedMark?.let { parkingMarks.restore(it) }
        afterEdit()
        return true
    }
}
