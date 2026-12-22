package com.bagelorb.dudepark.core.database

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        LocEntity::class,
        ActivityEstimateEntity::class,
        SettingsSnapshotEntity::class,
        LabelEntity::class,
        ParkingMarkEntity::class,
    ],
    version = DudeParkDatabase.VERSION,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class DudeParkDatabase : RoomDatabase() {
    abstract fun locDao(): LocDao

    abstract fun activityEstimateDao(): ActivityEstimateDao

    abstract fun settingsSnapshotDao(): SettingsSnapshotDao

    abstract fun labelDao(): LabelDao

    abstract fun parkingMarkDao(): ParkingMarkDao

    companion object {
        /** Keep in step with the exported schema; `scripts/version-table.py` reads it from here. */
        const val VERSION = 4

        const val FILE_NAME = "dudepark.db"
    }
}
