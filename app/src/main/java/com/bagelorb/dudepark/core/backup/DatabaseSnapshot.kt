package com.bagelorb.dudepark.core.backup

import androidx.room.RoomDatabase
import java.io.File

/** A consistent copy of the live database in one file, made with `VACUUM INTO` while the app keeps using the database. */
class DatabaseSnapshot(private val database: RoomDatabase, private val cacheFile: File) {
    /** Replaces [cacheFile] with a fresh snapshot and returns it. */
    fun take(): File {
        cacheFile.parentFile?.mkdirs()
        cacheFile.delete() // VACUUM INTO refuses to overwrite
        // Outside a transaction (VACUUM can't run inside one), straight on the SQLite database.
        database.openHelper.writableDatabase.execSQL("VACUUM INTO '${cacheFile.path.replace("'", "''")}'")
        return cacheFile
    }
}
