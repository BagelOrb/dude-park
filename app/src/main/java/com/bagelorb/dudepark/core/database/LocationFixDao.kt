package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocationFixDao {
    @Insert
    suspend fun insert(entity: LocationFixEntity)

    @Query("SELECT * FROM location_fix ORDER BY time_millis ASC, id ASC")
    fun observeAll(): Flow<List<LocationFixEntity>>

    @Query("SELECT COUNT(*) FROM location_fix")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM location_fix ORDER BY time_millis DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<LocationFixEntity?>
}
