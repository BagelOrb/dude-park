package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.ParkPinDao
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.ParkPin
import com.bagelorb.dudepark.core.model.PinRemoval
import com.bagelorb.dudepark.core.model.Vehicle
import com.bagelorb.dudepark.domain.pins.PinChanges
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

    /** Stores [changes], all or none. */
    suspend fun apply(changes: PinChanges)

    /** Stores the new [vehicle] as that of the pin; false, and nothing is stored, if there is no such pin or it has one. */
    suspend fun giveVehicle(id: Long, vehicle: Vehicle): Boolean

    /**
     * Stores [after] in place of the pins [before] (the same ones), all or none. A vehicle in it with a negative id is new and stored
     * too. Returns [after] as stored, or null when one of the pins is no longer as given, or a pin of their transport was added that is
     * not among the [known] ids.
     */
    suspend fun replace(before: List<ParkPin>, after: List<ParkPin>, known: Set<Long>): List<ParkPin>?
}

class RoomParkPinRepository(
    private val dao: ParkPinDao,
    private val vehicles: VehicleRepository,
    private val clock: Clock,
) : ParkPinRepository {
    override fun observeParked(): Flow<List<ParkPin>> = dao.observeParked().withVehicles()

    override fun observeAll(): Flow<List<ParkPin>> = dao.observeAll().withVehicles()

    override suspend fun parkedOrSince(fromMillis: Long): List<ParkPin> = flowOf(dao.parkedOrSince(fromMillis)).withVehicles().first()

    private fun Flow<List<ParkPinEntity>>.withVehicles(): Flow<List<ParkPin>> = combine(this, vehicles.observeAll()) { rows, vehicles ->
        val byId = vehicles.associateBy { it.id }
        rows.map { it.toModel(byId) }
    }

    override suspend fun apply(changes: PinChanges) {
        val now = clock.millis()
        val added = changes.added.map { new ->
            val removal = new.takenMillis?.let { PinRemoval(it, PinRemoval.By.TRIP) }
            ParkPin(0, new.timeMillis, new.place.latitude, new.place.longitude, new.transport, now, removal)
                .toEntity().copy(vehicleId = new.vehicleId)
        }
        dao.change(changes.removed, changes.restored, added, changes.vehicles, PinRemoval.By.TRIP.name)
    }

    override suspend fun giveVehicle(id: Long, vehicle: Vehicle): Boolean = dao.giveVehicle(id, vehicle.copy(id = 0).toEntity())

    override suspend fun replace(before: List<ParkPin>, after: List<ParkPin>, known: Set<Long>): List<ParkPin>? {
        val made = after.mapNotNull { it.vehicle }.filter { it.id < 0 }.distinct()
        val ids = dao.replace(before.map(ParkPin::toEntity), after.map(ParkPin::toEntity), made.map(Vehicle::toEntity), known)
            ?: return null
        return after.map { pin -> pin.copy(vehicle = pin.vehicle?.let { it.copy(id = ids[it.id] ?: it.id) }) }
    }

    override suspend fun remove(id: Long): Boolean = dao.remove(id, clock.millis(), PinRemoval.By.USER.name) > 0

    override suspend fun putBack(id: Long): Boolean = dao.putBack(id, PinRemoval.By.USER.name) > 0
}
