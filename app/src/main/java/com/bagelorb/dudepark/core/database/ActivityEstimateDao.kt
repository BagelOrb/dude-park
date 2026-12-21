package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ActivityEstimateDao {
    @Insert
    suspend fun insert(entity: ActivityEstimateEntity)

    @Query("SELECT * FROM activity_estimate ORDER BY time_millis ASC, id ASC")
    fun observeAll(): Flow<List<ActivityEstimateEntity>>

    @Query("SELECT * FROM activity_estimate ORDER BY time_millis DESC, id DESC LIMIT 1")
    fun observeLatest(): Flow<ActivityEstimateEntity?>
}
