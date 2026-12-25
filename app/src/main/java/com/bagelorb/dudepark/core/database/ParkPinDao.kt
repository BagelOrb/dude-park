package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ParkPinDao {
    @Insert
    suspend fun insertAll(entities: List<ParkPinEntity>)

    /** Marks a pin that is still there as removed; how many were. */
    @Query("UPDATE park_pins SET removed_millis = :atMillis, removed_by = :by WHERE id = :id AND removed_millis IS NULL")
    suspend fun remove(id: Long, atMillis: Long, by: String): Int

    /** Takes back a removal by [by]; how many there were. */
    @Query("UPDATE park_pins SET removed_millis = NULL, removed_by = NULL WHERE id = :id AND removed_by = :by")
    suspend fun putBack(id: Long, by: String): Int

    /** Says which vehicle the pin is of; how many pins there were with that id. */
    @Query("UPDATE park_pins SET vehicle_id = :vehicleId WHERE id = :id")
    suspend fun setVehicle(id: Long, vehicleId: Long): Int

    /** Applies what trips change: [removed] has the time per id, [restored] the ids whose removal by a trip is taken back. */
    @Transaction
    suspend fun change(removed: Map<Long, Long>, restored: Set<Long>, added: List<ParkPinEntity>, by: String) {
        removed.forEach { (id, atMillis) -> remove(id, atMillis, by) }
        restored.forEach { putBack(it, by) }
        insertAll(added)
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
