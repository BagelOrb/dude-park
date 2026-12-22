package com.bagelorb.dudepark.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface SettingsSnapshotDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SettingsSnapshotEntity)

    /** The mirror row, or null if none was written yet (or the database comes from before the table existed). */
    @Query("SELECT * FROM settings_snapshot WHERE id = 1")
    suspend fun get(): SettingsSnapshotEntity?
}
