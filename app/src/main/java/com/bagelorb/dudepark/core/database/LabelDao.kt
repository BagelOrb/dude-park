package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/** What a restore needs of the `labels` table ([LabelEntity]): read the rows of both databases and add those that are missing. */
@Dao
interface LabelDao {
    /** Inserts the rows with the ids they carry (id 0 gets a new one). */
    @Insert
    suspend fun insertAll(entities: List<LabelEntity>)

    @Query("SELECT * FROM labels ORDER BY start_millis ASC, id ASC")
    suspend fun getAll(): List<LabelEntity>
}
