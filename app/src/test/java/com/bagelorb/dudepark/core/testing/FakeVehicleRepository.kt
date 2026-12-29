package com.bagelorb.dudepark.core.testing

import com.bagelorb.dudepark.core.data.VehicleRepository
import com.bagelorb.dudepark.core.model.Vehicle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** In-memory [VehicleRepository]; ids count up from 1. */
class FakeVehicleRepository : VehicleRepository {
    private val vehicles = MutableStateFlow<List<Vehicle>>(emptyList())

    val stored: List<Vehicle> get() = vehicles.value

    override fun observeAll() = vehicles

    /** Stores a new [vehicle], as the first pin of one does, and returns its id. */
    fun add(vehicle: Vehicle): Long {
        val id = (stored.maxOfOrNull { it.id } ?: 0) + 1
        vehicles.update { it + vehicle.copy(id = id) }
        return id
    }

    override suspend fun update(vehicle: Vehicle): Boolean {
        if (stored.none { it.id == vehicle.id }) return false
        vehicles.update { all -> all.map { if (it.id == vehicle.id) vehicle else it } }
        return true
    }

    override suspend fun delete(id: Long) = vehicles.update { all -> all.filterNot { it.id == id } }
}
