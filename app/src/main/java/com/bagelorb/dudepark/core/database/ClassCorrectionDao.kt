package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ClassCorrectionDao {
    @Insert
    suspend fun insert(entity: ClassCorrectionEntity): Long

    @Insert
    suspend fun insertAll(entities: List<ClassCorrectionEntity>)

    /** Returns how many rows it deleted, as does [deleteOverlapping]. */
    @Query("DELETE FROM class_corrections WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("DELETE FROM class_corrections WHERE start_millis < :toMillis AND end_millis > :fromMillis")
    suspend fun deleteOverlapping(fromMillis: Long, toMillis: Long): Int

    @Query("SELECT * FROM class_corrections ORDER BY created_millis ASC, id ASC")
    suspend fun getAll(): List<ClassCorrectionEntity>

    /** All of them, the one made last at the end. */
    @Query("SELECT * FROM class_corrections ORDER BY created_millis ASC, id ASC")
    fun observeAll(): Flow<List<ClassCorrectionEntity>>
}
