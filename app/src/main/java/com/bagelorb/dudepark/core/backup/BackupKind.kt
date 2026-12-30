package com.bagelorb.dudepark.core.backup

import android.database.DatabaseErrorHandler
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.time.Instant

/** What a backup copy holds. */
enum class BackupKind {
    /** Everything but the location log and the activity estimates: what can't be replaced, and is small. */
    SMALL,

    /** The whole database. */
    FULL,
}

/**
 * What a backup copy says about itself, in a table of its own that Room doesn't look at: its [kind], and that it holds the data as it
 * was at [madeAt]. Copies made by earlier versions of the app don't say anything.
 */
data class CopyInfo(val kind: BackupKind, val madeAt: Instant) {
    /** Adds this to the database in [file]. */
    fun writeTo(file: File) = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, LeaveDamaged).use {
        it.execSQL("CREATE TABLE $TABLE (kind TEXT NOT NULL, made_millis INTEGER NOT NULL)")
        it.execSQL("INSERT INTO $TABLE VALUES (?, ?)", arrayOf<Any>(kind.name, madeAt.toEpochMilli()))
    }

    companion object {
        private const val TABLE = "backup_copy"

        /** What the copy opened as [database] says; null when it says nothing, or something that only a newer app knows. */
        fun of(database: SQLiteDatabase): CopyInfo? {
            if (DatabaseUtils.longForQuery(database, "SELECT COUNT(*) FROM sqlite_master WHERE name = '$TABLE'", null) == 0L) return null
            return database.rawQuery("SELECT kind, made_millis FROM $TABLE", null).use { row ->
                if (!row.moveToFirst()) return null
                val kind = BackupKind.entries.firstOrNull { it.name == row.getString(0) } ?: return null
                CopyInfo(kind, Instant.ofEpochMilli(row.getLong(1)))
            }
        }
    }
}

/** For a copy in the cache: Android would delete a damaged database, and whatever is attached to it. */
internal val LeaveDamaged = DatabaseErrorHandler { }

/** Deletes the database [file] and what SQLite keeps beside it. */
internal fun deleteWithSidecars(file: File) {
    listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
}
