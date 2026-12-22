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
    @Query("UPDATE park_pins SET removed_millis = :atMillis WHERE id IN (:ids) AND removed_millis IS NULL")
    suspend fun remove(ids: List<Long>, atMillis: Long): Int

    @Query("UPDATE park_pins SET removed_millis = NULL WHERE id = :id AND removed_millis IS NOT NULL")
    suspend fun putBack(id: Long): Int

    @Transaction
    suspend fun change(removedIds: List<Long>, atMillis: Long, added: List<ParkPinEntity>) {
        if (removedIds.isNotEmpty()) remove(removedIds, atMillis)
        insertAll(added)
    }

    @Query("SELECT * FROM park_pins ORDER BY time_millis ASC, id ASC")
    suspend fun getAll(): List<ParkPinEntity>

    /** The pins that are still there, and the removed ones of `fromMillis` or later. */
    @Query("SELECT * FROM park_pins WHERE removed_millis IS NULL OR time_millis >= :fromMillis ORDER BY time_millis ASC, id ASC")
    suspend fun parkedOrSince(fromMillis: Long): List<ParkPinEntity>

    @Query("SELECT * FROM park_pins WHERE removed_millis IS NULL ORDER BY time_millis ASC, id ASC")
    fun observeParked(): Flow<List<ParkPinEntity>>
}
