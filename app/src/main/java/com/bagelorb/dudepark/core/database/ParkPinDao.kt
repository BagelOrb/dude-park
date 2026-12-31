package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** What was stored anew: the ids of the [vehicles] by the ones they were given with, and of the [pins] in their order. */
data class NewIds(val vehicles: Map<Long, Long>, val pins: List<Long>)

@Dao
interface ParkPinDao : VehicleLinkDao {
    /** Returns their ids, in the same order. */
    @Insert
    suspend fun insertAll(entities: List<ParkPinEntity>): List<Long>

    /** Marks a pin that is still there as removed; how many were. */
    @Query("UPDATE park_pins SET removed_millis = :atMillis, removed_by = :by WHERE id = :id AND removed_millis IS NULL")
    suspend fun remove(id: Long, atMillis: Long, by: String): Int

    /** Marks a pin as removed by a trip, also when it was already, but not when that was [by the user][unless]. */
    @Query(
        "UPDATE park_pins SET removed_millis = :atMillis, removed_by = :by WHERE id = :id AND " +
            "(removed_by IS NULL OR removed_by != :unless)",
    )
    suspend fun removeAgain(id: Long, atMillis: Long, by: String, unless: String)

    /** Takes back a removal by [by]; how many there were. */
    @Query("UPDATE park_pins SET removed_millis = NULL, removed_by = NULL WHERE id = :id AND removed_by = :by")
    suspend fun putBack(id: Long, by: String): Int

    /** Takes back a removal, but not one [by the user][unless]. */
    @Query("UPDATE park_pins SET removed_millis = NULL, removed_by = NULL WHERE id = :id AND removed_by != :unless")
    suspend fun putBackUnless(id: Long, unless: String)

    /**
     * Applies what trips change: [removed] has the time per id, [restored] the ids whose removal is taken back, [vehicles] the
     * vehicle per id. Returns the ids of the [added] ones, in the same order.
     */
    @Transaction
    suspend fun change(
        removed: Map<Long, Long>,
        restored: Set<Long>,
        added: List<ParkPinEntity>,
        vehicles: Map<Long, Long>,
        by: String,
        byUser: String,
    ): List<Long> {
        vehicles.forEach { (id, vehicleId) -> setVehicle(id, vehicleId) }
        removed.forEach { (id, atMillis) -> removeAgain(id, atMillis, by, byUser) }
        restored.forEach { putBackUnless(it, byUser) }
        return insertAll(added)
    }

    @Update
    suspend fun update(entities: List<ParkPinEntity>)

    /**
     * Stores [after] in place of the rows [before], and of its [vehicles] whether they are tracked, or the whole vehicle when
     * its id is negative. A row with id 0 is new, and one that is only in [before] goes. What the user added to a pin meanwhile stays.
     * Returns the ids of the vehicles and pins that are new; null, with nothing stored, when one of the rows has changed otherwise or
     * their transport has another than the [known] ids.
     */
    @Transaction
    suspend fun replace(
        before: List<ParkPinEntity>,
        after: List<ParkPinEntity>,
        vehicles: List<VehicleEntity>,
        known: Set<Long>,
    ): NewIds? {
        val rowsNow = getAll().associateBy { it.id }
        val expected = before.associateBy { it.id }
        val transports = before.map { it.transport }
        if (before.any { it.withoutDetails() != rowsNow[it.id]?.withoutDetails() }) return null
        if (rowsNow.values.any { it.transport in transports && it.id !in known }) return null
        val (made, stored) = vehicles.partition { it.id < 0 }
        stored.forEach { if (it.isTracked) setTracked(it.id) else setOther(it.id) }
        val ids = made.associate { it.id to insertVehicle(it.toModel().copy(id = 0).toEntity()) }
        val (added, changed) = after.map { it.copy(vehicleId = ids[it.vehicleId] ?: it.vehicleId) }.partition { it.id == 0L }
        update(changed.map { it.withDetailsOf(rowsNow.getValue(it.id), expected.getValue(it.id)) })
        delete(before.filter { row -> after.none { it.id == row.id } })
        return NewIds(ids, insertAll(added))
    }

    @Delete
    suspend fun delete(entities: List<ParkPinEntity>)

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
