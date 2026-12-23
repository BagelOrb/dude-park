package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LabelDao {
    /** Inserts the rows with the ids they carry (id 0 gets a new one). */
    @Insert
    suspend fun insertAll(entities: List<LabelEntity>)

    @Update
    suspend fun update(entity: LabelEntity)

    @Query("DELETE FROM labels WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("SELECT * FROM labels WHERE id = :id")
    suspend fun get(id: Long): LabelEntity?

    @Query("SELECT COALESCE(MAX(id), 0) FROM labels")
    suspend fun maxId(): Long

    @Query("SELECT * FROM labels ORDER BY start_millis ASC, id ASC")
    suspend fun getAll(): List<LabelEntity>

    /** Labels overlapping `[fromMillis, toMillis)`, oldest first. */
    @Query("SELECT * FROM labels WHERE start_millis < :toMillis AND end_millis > :fromMillis ORDER BY start_millis ASC, id ASC")
    suspend fun overlapping(fromMillis: Long, toMillis: Long): List<LabelEntity>

    @Query("SELECT * FROM labels WHERE start_millis < :toMillis AND end_millis > :fromMillis ORDER BY start_millis ASC, id ASC")
    fun observeOverlapping(fromMillis: Long, toMillis: Long): Flow<List<LabelEntity>>

    @Query(
        "SELECT * FROM labels WHERE id > :afterId AND start_millis < :toMillis " +
            "AND end_millis > :fromMillis ORDER BY id ASC LIMIT :limit",
    )
    suspend fun page(afterId: Long, fromMillis: Long, toMillis: Long, limit: Int): List<LabelEntity>

    @Query("SELECT COUNT(*) FROM labels WHERE start_millis < :toMillis AND end_millis > :fromMillis")
    suspend fun countOverlapping(fromMillis: Long, toMillis: Long): Int

    @Query("SELECT COUNT(*) FROM labels")
    fun observeCount(): Flow<Int>

    /** The total length of all labels, for About. */
    @Query("SELECT COALESCE(SUM(end_millis - start_millis), 0) FROM labels")
    fun observeLabelledMillis(): Flow<Long>
}

@Dao
interface ParkingMarkDao {
    @Insert
    suspend fun insert(entity: ParkingMarkEntity): Long

    @Insert
    suspend fun insertAll(entities: List<ParkingMarkEntity>)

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
