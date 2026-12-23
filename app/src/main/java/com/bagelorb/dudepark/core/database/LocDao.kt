package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocDao {
    @Insert
    suspend fun insert(entity: LocEntity)

    @Insert
    suspend fun insertAll(entities: List<LocEntity>)

    /** The times of all locs, to skip duplicates when merging a backup. */
    @Query("SELECT time_millis FROM location_fix")
    suspend fun times(): List<Long>

    @Query("SELECT * FROM location_fix ORDER BY time_millis ASC, id ASC")
    suspend fun getAll(): List<LocEntity>

    @Query("SELECT * FROM location_fix ORDER BY time_millis ASC, id ASC")
    fun observeAll(): Flow<List<LocEntity>>

    /** Rows with `time_millis` in `[fromMillis, toMillis)`, oldest first. */
    @Query("SELECT * FROM location_fix WHERE time_millis >= :fromMillis AND time_millis < :toMillis ORDER BY time_millis ASC, id ASC")
    fun observeBetween(fromMillis: Long, toMillis: Long): Flow<List<LocEntity>>

    /** The next [limit] rows after row [afterId] (keyset paging on `id`) with `time_millis` in `[fromMillis, toMillis)`. */
    @Query(
        "SELECT * FROM location_fix WHERE id > :afterId AND time_millis >= :fromMillis " +
            "AND time_millis < :toMillis ORDER BY id ASC LIMIT :limit",
    )
    suspend fun page(afterId: Long, fromMillis: Long, toMillis: Long, limit: Int): List<LocEntity>

    @Query("SELECT COUNT(*) FROM location_fix WHERE time_millis >= :fromMillis AND time_millis < :toMillis")
    suspend fun countBetween(fromMillis: Long, toMillis: Long): Int

    @Query("SELECT COUNT(*) FROM location_fix")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM location_fix ORDER BY time_millis ASC, id ASC LIMIT 1")
    fun observeOldest(): Flow<LocEntity?>

    @Query("SELECT * FROM location_fix ORDER BY time_millis DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<LocEntity?>
}
