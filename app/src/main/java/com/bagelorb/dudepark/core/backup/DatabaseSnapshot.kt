package com.bagelorb.dudepark.core.backup

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.bagelorb.dudepark.core.database.LOG_TABLES
import com.bagelorb.dudepark.core.database.SETTINGS_TABLE
import java.io.File
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant

/**
 * A database in [file] with what the live one held at [madeAt]. [content] is a digest of what a small one holds: equal for equal data,
 * whenever it was made. It is null for a full one, which is too large to read again for that.
 */
class Snapshot(val file: File, val kind: BackupKind, val madeAt: Instant, val content: String?)

/** Makes a consistent copy of the live database in one file, while the app keeps using the database. */
class DatabaseSnapshot(private val database: RoomDatabase, private val cacheFile: File, private val clock: Clock) {
    /** Replaces [cacheFile] with a fresh snapshot; null, and no file, for a small one that would hold nothing but settings. */
    fun take(kind: BackupKind): Snapshot? {
        cacheFile.parentFile?.mkdirs()
        deleteWithSidecars(cacheFile) // VACUUM INTO refuses to overwrite
        val madeAt = clock.instant()
        val content = when (kind) {
            BackupKind.FULL -> {
                // Outside a transaction (VACUUM can't run inside one), straight on the SQLite database.
                database.openHelper.writableDatabase.execSQL("VACUUM INTO '${cacheFile.path.replace("'", "''")}'")
                null
            }
            BackupKind.SMALL -> {
                val rows = copyAllButLog()
                if (rows == 0) {
                    deleteWithSidecars(cacheFile)
                    return null
                }
                digestOf(cacheFile)
            }
        }
        CopyInfo(kind, madeAt).writeTo(cacheFile)
        return Snapshot(cacheFile, kind, madeAt, content)
    }

    /**
     * Writes a complete database whose [LOG_TABLES] are empty, so that a restore reads it like any other. Every other table is copied,
     * also one that is added later. Returns how many rows there are besides the settings.
     */
    private fun copyAllButLog(): Int {
        val live = database.openHelper.writableDatabase
        val flags = SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.OPEN_READWRITE
        return SQLiteDatabase.openDatabase(cacheFile.path, null, flags, LeaveDamaged).use { copy ->
            // What is written meanwhile waits, so that all tables are of the same moment.
            live.beginTransactionNonExclusive()
            copy.beginTransaction()
            try {
                val rows = live.createStatements().onEach { copy.execSQL(it.sql) }.filter { it.isTable && it.name !in LOG_TABLES }
                    .associate { it.name to copyRows(it.name, live, copy) }
                copy.version = live.version
                copy.setTransactionSuccessful()
                rows.filterKeys { it !in NO_DATA }.values.sum()
            } finally {
                copy.endTransaction()
                if (live.isOpen) live.endTransaction() // damage closes it
            }
        }
    }

    private class Creation(val name: String, val isTable: Boolean, val sql: String)

    /** Of the tables first, then of their indices; without what SQLite and Android make themselves. */
    private fun SupportSQLiteDatabase.createStatements(): List<Creation> = query(
        "SELECT name, type, sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT GLOB 'sqlite_*' AND name != 'android_metadata' " +
            "ORDER BY type = 'table' DESC, name",
    ).use { row ->
        List(row.count) {
            row.moveToPosition(it)
            Creation(row.getString(0), row.getString(1) == "table", row.getString(2))
        }
    }

    /** Row by row, as all photos may not fit in memory. Returns how many there were. */
    private fun copyRows(table: String, live: SupportSQLiteDatabase, copy: SQLiteDatabase): Int =
        live.query("SELECT * FROM `$table`").use { row ->
            val columns = row.columnNames.joinToString { "`$it`" }
            val values = row.columnNames.joinToString { "?" }
            copy.compileStatement("INSERT INTO `$table` ($columns) VALUES ($values)").use { insert ->
                while (row.moveToNext()) {
                    repeat(row.columnCount) { insert.bind(it, row) }
                    insert.executeInsert()
                }
            }
            row.count
        }

    private fun SQLiteStatement.bind(column: Int, row: Cursor) {
        when (row.getType(column)) {
            Cursor.FIELD_TYPE_NULL -> bindNull(column + 1)
            Cursor.FIELD_TYPE_INTEGER -> bindLong(column + 1, row.getLong(column))
            Cursor.FIELD_TYPE_FLOAT -> bindDouble(column + 1, row.getDouble(column))
            Cursor.FIELD_TYPE_BLOB -> bindBlob(column + 1, row.getBlob(column))
            else -> bindString(column + 1, row.getString(column))
        }
    }

    /** Of the whole file: the same rows, written in the same order, give the same bytes. */
    private fun digestOf(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { digest.update(buffer, 0, it) }
        }
        return digest.digest().toHexString()
    }

    private companion object {
        val NO_DATA = setOf(SETTINGS_TABLE, "room_master_table")
    }
}
