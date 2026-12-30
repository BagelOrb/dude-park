package com.bagelorb.dudepark.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.io.File

/**
 * Opens the database as Room does by default, except that a file which SQLite finds damaged is renamed to `<name>.corrupt` instead of
 * deleted (then `.corrupt2` and so on; none is replaced or deleted). Room then begins an empty one. [onDamaged] runs just before that, so
 * it must have stored what it wants to remember when it returns. [onUnusable] runs after damage that was found in an open database: Room
 * can't go on with it, so the process has to start again. [onClosing] runs just before the closing that comes first, which makes the
 * queries of other threads fail.
 */
class SetAsideOpenHelperFactory(
    private val onDamaged: () -> Unit,
    private val onClosing: () -> Unit,
    private val onUnusable: () -> Unit,
    private val log: (message: String) -> Unit,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val name = requireNotNull(configuration.name) { "A database in memory has no file to set aside" }
        val files = DatabaseFiles(configuration.context.getDatabasePath(name))
        val keeping = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
            .name(name)
            .callback(SetAsideCallback(configuration.callback, files))
            .noBackupDirectory(configuration.useNoBackupDirectory)
            .allowDataLossOnRecovery(false) // it would delete a database that doesn't open
            .build()
        return FrameworkSQLiteOpenHelperFactory().create(keeping)
    }

    private inner class SetAsideCallback(
        private val room: SupportSQLiteOpenHelper.Callback,
        private val files: DatabaseFiles,
    ) : SupportSQLiteOpenHelper.Callback(room.version) {
        /** Whether a database that was in use has been set aside since the app started. */
        private var isUsedOneSetAside = false

        override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)

        override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = room.onUpgrade(db, oldVersion, newVersion)

        override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
            room.onDowngrade(db, oldVersion, newVersion)

        override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)

        /**
         * Called while opening, when [db] isn't open and Android tries again afterwards, or for a query on an open one, which then has
         * to be closed. Room can't go on with a closed database: its queries fail until the app starts again. Several threads can run
         * into the same damage, and the later ones may come when something opened the new database already. That one must stay, so only
         * the first call for a database in use counts; if the new one is damaged too, that shows at the next start.
         */
        @Synchronized
        override fun onCorruption(db: SupportSQLiteDatabase) {
            if (isUsedOneSetAside) {
                log("The database is damaged again, or still; left as it is until the next start")
                return
            }
            val isInUse = db.isOpen
            onDamaged()
            // Before closing, as that would still write to the damaged file. The open connections follow the files to their new names.
            val aside = files.setAside()
            log("The database is damaged, and " + if (aside == null) "couldn't be set aside" else "was set aside as ${aside.name}")
            if (isInUse) {
                isUsedOneSetAside = true
                val isWorthRestarting = aside != null // else the next start would only find the same damage
                if (isWorthRestarting) onClosing()
                db.close()
                if (isWorthRestarting) onUnusable()
            }
        }
    }
}

/** The file of a database and those SQLite keeps beside it, which belong together: the `-wal` holds the newest rows. */
internal class DatabaseFiles(private val main: File) {
    /** Renames them all, and returns the new main file; null if that failed, and then they are where they were. */
    fun setAside(): File? {
        val aside = generateSequence(1) { it + 1 }
            .map { File(main.path + SUFFIX + if (it == 1) "" else "$it") }
            .first { candidate -> PARTS.none { File(candidate.path + it).exists() } }
        val moved = mutableListOf<String>()
        // The main file last: SQLite deletes a -wal that it finds without one.
        PARTS.filter { File(main.path + it).exists() }.forEach { part ->
            if (!File(main.path + part).renameTo(File(aside.path + part))) {
                moved.forEach { File(aside.path + it).renameTo(File(main.path + it)) }
                return null
            }
            moved += part
        }
        return aside
    }

    private companion object {
        const val SUFFIX = ".corrupt"
        val PARTS = listOf("-wal", "-journal", "-shm", "")
    }
}
