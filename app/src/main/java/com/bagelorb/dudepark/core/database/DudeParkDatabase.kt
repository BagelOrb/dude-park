package com.bagelorb.dudepark.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LocationFixEntity::class], version = DudeParkDatabase.VERSION)
abstract class DudeParkDatabase : RoomDatabase() {
    abstract fun locationFixDao(): LocationFixDao

    companion object {
        /** Keep in step with the exported schema; `scripts/version-table.py` reads it from here. */
        const val VERSION = 1
        const val FILE_NAME = "dudepark.db"
    }
}
