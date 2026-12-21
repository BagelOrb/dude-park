package com.bagelorb.dudepark.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [LocationFixEntity::class, ActivityEstimateEntity::class],
    version = DudeParkDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class DudeParkDatabase : RoomDatabase() {
    abstract fun locationFixDao(): LocationFixDao

    abstract fun activityEstimateDao(): ActivityEstimateDao

    companion object {
        /** Keep in step with the exported schema; `scripts/version-table.py` reads it from here. */
        const val VERSION = 2

        const val FILE_NAME = "dudepark.db"
    }
}
