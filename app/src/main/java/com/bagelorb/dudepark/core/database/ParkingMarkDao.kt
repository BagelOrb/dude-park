package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ParkingMarkDao {
    @Insert
    suspend fun insert(entity: ParkingMarkEntity): Long

    /** Returns their ids, in the same order. */
    @Insert
    suspend fun insertAll(entities: List<ParkingMarkEntity>): List<Long>

    @Update
    suspend fun update(entity: ParkingMarkEntity)

    @Query("DELETE FROM parking_marks WHERE id = :id")
    suspend fun delete(id: Long): Int

    @Query("SELECT * FROM parking_marks WHERE id = :id")
    suspend fun get(id: Long): ParkingMarkEntity?

    @Query("SELECT * FROM parking_marks ORDER BY time_millis ASC, id ASC")
    suspend fun getAll(): List<ParkingMarkEntity>

    /** Marks with `time_millis` in `[fromMillis, toMillis)`, oldest first. */
    @Query("SELECT * FROM parking_marks WHERE time_millis >= :fromMillis AND time_millis < :toMillis ORDER BY time_millis ASC, id ASC")
    fun observeBetween(fromMillis: Long, toMillis: Long): Flow<List<ParkingMarkEntity>>

    @Query(
        "SELECT * FROM parking_marks WHERE id > :afterId AND time_millis >= :fromMillis " +
            "AND time_millis < :toMillis ORDER BY id ASC LIMIT :limit",
    )
    suspend fun page(afterId: Long, fromMillis: Long, toMillis: Long, limit: Int): List<ParkingMarkEntity>

    @Query("SELECT COUNT(*) FROM parking_marks WHERE time_millis >= :fromMillis AND time_millis < :toMillis")
    suspend fun countBetween(fromMillis: Long, toMillis: Long): Int

    @Query("SELECT COUNT(*) FROM parking_marks")
    fun observeCount(): Flow<Int>
}
