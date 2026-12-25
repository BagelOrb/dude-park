package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface VehicleDao {
    @Insert
    suspend fun insert(entity: VehicleEntity): Long

    /** How many were there to change. */
    @Update
    suspend fun update(entity: VehicleEntity): Int

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM vehicles ORDER BY id ASC")
    suspend fun getAll(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles ORDER BY id ASC")
    fun observeAll(): Flow<List<VehicleEntity>>
}
