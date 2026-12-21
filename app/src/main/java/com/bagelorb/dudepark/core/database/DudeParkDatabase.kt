package com.bagelorb.dudepark.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LocationFixEntity::class], version = 1)
abstract class DudeParkDatabase : RoomDatabase() {
    abstract fun locationFixDao(): LocationFixDao

    companion object {
        const val FILE_NAME = "dudepark.db"
    }
}
