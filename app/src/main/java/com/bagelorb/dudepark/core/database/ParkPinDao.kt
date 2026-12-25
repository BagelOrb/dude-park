package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ParkPinDao {
    /** Returns their ids, in the same order. */
    @Insert
    suspend fun insertAll(entities: List<ParkPinEntity>): List<Long>

    /** Marks a pin that is still there as removed; how many were. */
    @Query("UPDATE park_pins SET removed_millis = :atMillis, removed_by = :by WHERE id = :id AND removed_millis IS NULL")
    suspend fun remove(id: Long, atMillis: Long, by: String): Int

    /** Takes back a removal by [by]; how many there were. */
    @Query("UPDATE park_pins SET removed_millis = NULL, removed_by = NULL WHERE id = :id AND removed_by = :by")
    suspend fun putBack(id: Long, by: String): Int

    /** Says which vehicle the pin is of, unless that is known; how many pins it did so for. */
    @Query("UPDATE park_pins SET vehicle_id = :vehicleId WHERE id = :id AND vehicle_id IS NULL")
    suspend fun setVehicle(id: Long, vehicleId: Long): Int

    @Insert
    suspend fun insertVehicle(entity: VehicleEntity): Long

    @Query("SELECT COUNT(*) FROM park_pins WHERE id = :id AND vehicle_id IS NULL")
    suspend fun countWithoutVehicle(id: Long): Int

    /** Stores the new [vehicle] as that of the pin, both or neither: neither when the pin is gone or has one. */
    @Transaction
    suspend fun giveVehicle(id: Long, vehicle: VehicleEntity): Boolean {
        if (countWithoutVehicle(id) == 0) return false
        return setVehicle(id, insertVehicle(vehicle)) > 0
    }

    /**
     * Applies what trips change: [removed] has the time per id, [restored] the ids whose removal by a trip is taken back, [vehicles] the
     * vehicle per id.
     */
    @Transaction
    suspend fun change(removed: Map<Long, Long>, restored: Set<Long>, added: List<ParkPinEntity>, vehicles: Map<Long, Long>, by: String) {
        vehicles.forEach { (id, vehicleId) -> setVehicle(id, vehicleId) }
        removed.forEach { (id, atMillis) -> remove(id, atMillis, by) }
        restored.forEach { putBack(it, by) }
        insertAll(added)
    }

    @Update
    suspend fun update(entities: List<ParkPinEntity>)

    /**
     * Stores [after] in place of the rows [before], and the [made] vehicles, by whose ids [after] knows them. What the user added to a
     * pin meanwhile stays. Returns the ids they got, by those; null, with nothing stored, when one of the rows has changed otherwise or
     * their transport has another than the [known] ids.
     */
    @Transaction
    suspend fun replace(
        before: List<ParkPinEntity>,
        after: List<ParkPinEntity>,
        made: List<VehicleEntity>,
        known: Set<Long>,
    ): Map<Long, Long>? {
        val stored = getAll().associateBy { it.id }
        val expected = before.associateBy { it.id }
        val transports = before.map { it.transport }
        if (before.any { it.withoutDetails() != stored[it.id]?.withoutDetails() }) return null
        if (stored.values.any { it.transport in transports && it.id !in known }) return null
        val ids = made.associate { it.id to insertVehicle(it.toModel().copy(id = 0).toEntity()) }
        val rows = after.map { it.withDetailsOf(stored.getValue(it.id), expected.getValue(it.id)) }
        update(rows.map { it.copy(vehicleId = ids[it.vehicleId] ?: it.vehicleId) })
        return ids
    }

    @Query("SELECT * FROM park_pins ORDER BY time_millis ASC, id ASC")
    suspend fun getAll(): List<ParkPinEntity>

    /** The pins that are still there, and the removed ones set or removed at `fromMillis` or later. */
    @Query(
        "SELECT * FROM park_pins WHERE removed_millis IS NULL OR removed_millis >= :fromMillis OR time_millis >= :fromMillis " +
            "ORDER BY time_millis ASC, id ASC",
    )
    suspend fun parkedOrSince(fromMillis: Long): List<ParkPinEntity>

    @Query("SELECT * FROM park_pins ORDER BY time_millis ASC, id ASC")
    fun observeAll(): Flow<List<ParkPinEntity>>

    @Query("SELECT * FROM park_pins WHERE removed_millis IS NULL ORDER BY time_millis ASC, id ASC")
    fun observeParked(): Flow<List<ParkPinEntity>>
}
