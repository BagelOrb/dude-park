package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ParkPinDao
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.PinDetailsDao
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.LatLon
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.domain.pins.PinChanges
import com.bagelorb.dudepark.domain.pins.vehicleLinks
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

/** The park pins as the screens see and edit them. */
interface ParkedPins {
    /** The pins that are there now, oldest first, whatever their age; emits again on each change. */
    fun observeParked(): Flow<List<ParkPin>>

    /** The user takes the pin away; false if it wasn't there. */
    suspend fun remove(id: Long): Boolean

    /** Takes [remove] back; false if there is nothing to take back. */
    suspend fun putBack(id: Long): Boolean
}

/** The stored park pins. A removed one stays stored, so that the trip it came from isn't given another. */
interface ParkPinRepository : ParkedPins {
    /** Every pin there ever was, the removed ones among them, oldest first; emits again on each change. */
    fun observeAll(): Flow<List<ParkPin>>

    /** The pins that are there now and the removed ones set or removed at [fromMillis] or later, oldest first. */
    suspend fun parkedOrSince(fromMillis: Long): List<ParkPin>

    /** Stores [changes], all or none. Returns the ids of the pins that were added. */
    suspend fun apply(changes: PinChanges): List<Long>

    /** Stores which vehicle each pin is of that has none yet: see [vehicleLinks]. */
    suspend fun linkVehicles(reachMeters: Double)

    /**
     * Puts the pin at [place] on the map, or only gives it another accuracy; it can be back to what the app had found. It stands there
     * now, so no trip from before takes it. False if there is no such pin.
     */
    suspend fun move(id: Long, place: LatLon): Boolean

    /**
     * Makes the vehicle at the pin a tracked one, on all its parkings, which says that it stands there; false if it is already, or
     * was and has been removed.
     */
    suspend fun claim(id: Long): Boolean

    /** A blank [note] is none; false if there is no such pin. */
    suspend fun setNote(id: Long, note: String?): Boolean

    /**
     * Stores [after] in place of the pins [before], all or none: one with id 0 is new, and one that isn't in it any more is deleted. A
     * vehicle in it with a negative id is new and stored too, and of another is stored whether it is tracked, but one with a name
     * or a look stays that. Returns [after] as stored, or null when one of the pins is no longer as given (but for what the user added to
     * it since, which it keeps), or a pin of their transport was added that is not among the [known] ids.
     */
    suspend fun replace(before: List<ParkPin>, after: List<ParkPin>, known: Set<Long>): List<ParkPin>?
}

class RoomParkPinRepository(
    private val dao: ParkPinDao,
    private val details: PinDetailsDao,
    private val vehicles: VehicleRepository,
    private val photos: ParkingPhotoRepository,
    private val clock: Clock,
) : ParkPinRepository {
    override fun observeParked(): Flow<List<ParkPin>> = dao.observeParked().complete()

    override fun observeAll(): Flow<List<ParkPin>> = dao.observeAll().complete()

    override suspend fun parkedOrSince(fromMillis: Long): List<ParkPin> = flowOf(dao.parkedOrSince(fromMillis)).complete().first()

    private fun Flow<List<ParkPinEntity>>.complete(): Flow<List<ParkPin>> =
        combine(this, vehicles.observeAll(), photos.observePins()) { rows, vehicles, photographed ->
            val byId = vehicles.associateBy { it.id }
            rows.map { it.toModel(byId, photographed) }
        }

    override suspend fun apply(changes: PinChanges): List<Long> {
        val now = clock.millis()
        val added = changes.added.map { new ->
            val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
            val (latitude, longitude, accuracy) = new.place
            ParkPin(0, new.timeMillis, latitude, longitude, new.transport, now, removal, accuracyMeters = accuracy)
                .toEntity().copy(vehicleId = new.vehicleId)
        }
        val notByUser = (PinRemoval.By.entries - PinRemoval.By.USER).map { it.name }
        return dao.change(changes.removed, changes.restored, added, changes.vehicles, PinRemoval.By.TRIP.name, notByUser)
    }

    override suspend fun linkVehicles(reachMeters: Double) = dao.linkVehicles { rows, stored ->
        val vehicles = stored.map { it.toModel() }
        val byId = vehicles.associateBy { it.id }
        vehicleLinks(rows.map { it.toModel(byId) }, vehicles, reachMeters).associate { it.vehicle.toEntity() to it.pinIds }
    }

    override suspend fun move(id: Long, place: LatLon): Boolean {
        val pin = details.get(id) ?: return false
        val to = place.takeUnless { it == LatLon(pin.lat, pin.lon, pin.accuracyMeters) }
        return details.move(id, to?.latitude, to?.longitude, to?.accuracyMeters, clock.millis()) > 0
    }

    override suspend fun claim(id: Long): Boolean = details.claim(id, clock.millis())

    override suspend fun setNote(id: Long, note: String?): Boolean = details.setNote(id, note?.takeIf { it.isNotBlank() }) > 0

    override suspend fun replace(before: List<ParkPin>, after: List<ParkPin>, known: Set<Long>): List<ParkPin>? {
        val used = after.mapNotNull { it.vehicle }.distinct()
        val ids = dao.replace(before.map(ParkPin::toEntity), after.map(ParkPin::toEntity), used.map(Vehicle::toEntity), known)
            ?: return null
        val added = ids.pins.iterator()
        return after.map { pin ->
            val vehicle = pin.vehicle?.let { it.copy(id = ids.vehicles[it.id] ?: it.id) }
            pin.copy(id = if (pin.id == 0L) added.next() else pin.id, vehicle = vehicle)
        }
    }

    override suspend fun remove(id: Long): Boolean = dao.remove(id, clock.millis(), PinRemoval.By.USER.name) > 0

    override suspend fun putBack(id: Long): Boolean = dao.putBack(id, PinRemoval.By.USER.name) > 0
}
