package com.bagelorb.dudepark.core.data

import com.bagelorb.dudepark.core.database.VehicleDao
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.model.Vehicle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The vehicles, tracked or not. */
interface VehicleRepository {
    /** All of them, the one made first first; emits again on each change. */
    fun observeAll(): Flow<List<Vehicle>>

    /** Stores a new [vehicle] and returns its id. */
    suspend fun add(vehicle: Vehicle): Long

    /** Stores [vehicle] in place of the one with its id; false if there is none. */
    suspend fun update(vehicle: Vehicle): Boolean

    /** Takes [add] back, for a vehicle that no pin is of; one that a pin is of stays. */
    suspend fun delete(id: Long)
}

class RoomVehicleRepository(private val dao: VehicleDao) : VehicleRepository {
    override fun observeAll(): Flow<List<Vehicle>> = dao.observeAll().map { rows -> rows.map(VehicleEntity::toModel) }

    override suspend fun add(vehicle: Vehicle): Long = dao.insert(vehicle.copy(id = 0).toEntity())

    override suspend fun update(vehicle: Vehicle): Boolean = dao.update(vehicle.toEntity()) > 0

    override suspend fun delete(id: Long) = dao.delete(id)
}
