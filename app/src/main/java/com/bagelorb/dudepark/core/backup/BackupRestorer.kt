package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.withTransaction
import com.bagelorb.dudepark.core.database.ActivityEstimateEntity
import com.bagelorb.dudepark.core.database.ClassCorrectionEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.LocEntity
import com.bagelorb.dudepark.core.database.ParkPinEntity
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.SpotPhotoDao
import com.bagelorb.dudepark.core.database.SpotPhotoEntity
import com.bagelorb.dudepark.core.database.VehicleEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import java.io.File
import java.io.InputStream
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What happened when a backup file was restored. */
sealed interface RestoreResult {
    /** The rows of the backup that weren't stored yet were added; the others were skipped, or brought up to date. */
    data class Restored(
        val locsAdded: Int,
        val locsSkipped: Int,
        val estimatesAdded: Int,
        val estimatesSkipped: Int,
        /** The settings the backup carried, or null for a backup older than settings in backups (or with an empty row). */
        val settings: SettingsSnapshot? = null,
        val marksAdded: Int = 0,
        val marksSkipped: Int = 0,
        /** Park pins, removed ones included. */
        val pinsAdded: Int = 0,
        val pinsSkipped: Int = 0,
        /** False for a small backup copy, which has no locs or estimates to add. */
        val holdsLog: Boolean = true,
    ) : RestoreResult {
        /** This and [other] as if they were one backup, with the settings that were saved last. */
        operator fun plus(other: Restored) = Restored(
            locsAdded + other.locsAdded, locsSkipped + other.locsSkipped,
            estimatesAdded + other.estimatesAdded, estimatesSkipped + other.estimatesSkipped,
            listOfNotNull(settings, other.settings).maxByOrNull { it.savedAt },
            marksAdded + other.marksAdded, marksSkipped + other.marksSkipped,
            pinsAdded + other.pinsAdded, pinsSkipped + other.pinsSkipped,
            holdsLog || other.holdsLog,
        )
    }

    /** The backup comes from a newer app (database version [fileVersion]); nothing was changed. */
    data class TooNew(val fileVersion: Int, val appVersion: Int) : RestoreResult

    /** The file couldn't be read as a Dude Park database; nothing was changed. */
    data object Unreadable : RestoreResult

    /** The backup was read, but adding it to the live database failed (rolled back, nothing was changed). */
    data object Failed : RestoreResult
}

/** Merges a picked backup file into the live database. The seam of the home screen's *Restore from backup*. */
interface DatabaseRestore {
    suspend fun restore(uri: String): RestoreResult
}

/** Opens the content behind a picked URI. Throws if it can't be opened. */
fun interface BackupFileOpener {
    fun open(uri: String): InputStream
}

/**
 * Restore by merge: copies the picked file to [cacheDir], opens it as a separate [DudeParkDatabase] (so Room migrates an
 * older version), and has a [RestoreMerge] add what it holds to [live]. Backups can be restored in any order: [restored] remembers what
 * came from which.
 */
class BackupRestorer(
    private val context: Context,
    private val live: DudeParkDatabase,
    private val opener: BackupFileOpener,
    private val restored: RestoredRowsStore,
    private val cacheDir: File,
    private val clock: Clock,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val log: (message: String, error: Throwable) -> Unit,
    /** Called with the URI after the backup's rows were added to [live]. */
    private val onRestored: (uri: String, result: RestoreResult.Restored) -> Unit,
) : DatabaseRestore {
    @Suppress("TooGenericExceptionCaught") // any file, from any provider: whatever it throws, the answer is "unreadable"; logged
    override suspend fun restore(uri: String): RestoreResult = withContext(dispatcher) {
        cacheDir.mkdirs()
        val copy = File(cacheDir, COPY_NAME)
        deleteWithSidecars(copy)
        try {
            opener.open(uri).use { input -> copy.outputStream().use { input.copyTo(it) } }
            val (version, info) = SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READONLY, LeaveDamaged)
                .use { it.version to CopyInfo.of(it) }
            when {
                version < 1 -> RestoreResult.Unreadable
                version > DudeParkDatabase.VERSION -> RestoreResult.TooNew(version, DudeParkDatabase.VERSION)
                else -> mergeFrom(copy, info).also { if (it is RestoreResult.Restored) onRestored(uri, it) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("Reading the backup file failed", e)
            RestoreResult.Unreadable
        } finally {
            deleteWithSidecars(copy)
        }
    }

    @Suppress("TooGenericExceptionCaught") // whatever the merge throws, the transaction rolls back and the user is told; logged
    private suspend fun mergeFrom(file: File, info: CopyInfo?): RestoreResult {
        val backup = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        try {
            // Opening the file migrates it; a file that isn't a Dude Park database fails here.
            val rows = BackupRows(
                locs = backup.locDao().getAll(),
                estimates = backup.activityEstimateDao().getAll(),
                labels = backup.labelDao().getAll(),
                corrections = backup.classCorrectionDao().getAll(),
                marks = backup.parkingMarkDao().getAll(),
                pins = backup.parkPinDao().getAll(),
                vehicles = backup.vehicleDao().getAll(),
                settings = backup.settingsSnapshotDao().get()?.toModel(),
            )
            return try {
                restored.changing.withLock {
                    val merge = RestoreMerge(live, rows, backup.spotPhotoDao(), info, restored.current, clock.instant())
                    merge.run().also { restored.save(merge.restored) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Adding the backup to the database failed", e)
                RestoreResult.Failed // the transaction was rolled back
            }
        } finally {
            backup.close()
        }
    }

    private companion object {
        const val COPY_NAME = "restore-copy.db"
    }
}
