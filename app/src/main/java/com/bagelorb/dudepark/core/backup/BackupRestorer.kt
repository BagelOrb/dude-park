package com.bagelorb.dudepark.core.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.withTransaction
import com.bagelorb.dudepark.core.database.ActivityEstimateEntity
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.LabelEntity
import com.bagelorb.dudepark.core.database.LocationFixEntity
import com.bagelorb.dudepark.core.database.ParkingMarkEntity
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.database.toModel
import com.bagelorb.dudepark.core.settings.SettingsSnapshot
import com.bagelorb.dudepark.domain.labels.LabelRestore
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What happened when a backup file was restored. */
sealed interface RestoreResult {
    /** The rows of the backup whose time wasn't stored yet were added; the others were skipped. */
    data class Restored(
        val fixesAdded: Int,
        val fixesSkipped: Int,
        val estimatesAdded: Int,
        val estimatesSkipped: Int,
        /** The settings the backup carried, or null for a backup from before T21 (or with an empty row). */
        val settings: SettingsSnapshot? = null,
        /** Label pieces added (a backup label clipped around live ones can give several, or none). */
        val labelsAdded: Int = 0,
        /** Backup labels that gave no piece: wholly covered by live labels, or only remnants under the minimum. */
        val labelsSkipped: Int = 0,
        val marksAdded: Int = 0,
        val marksSkipped: Int = 0,
    ) : RestoreResult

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
 * older version), and adds its fixes and activity estimates to [live], skipping rows whose time already exists.
 */
class BackupRestorer(
    private val context: Context,
    private val live: DudeParkDatabase,
    private val opener: BackupFileOpener,
    private val cacheDir: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Runs the merge into the live database; the app keeps label edits out of it and drops their undo history (`LabelEditor.replaceData`). */
    private val replacing: suspend (suspend () -> Unit) -> Unit = { it() },
) : DatabaseRestore {
    override suspend fun restore(uri: String): RestoreResult = withContext(dispatcher) {
        cacheDir.mkdirs()
        val copy = File(cacheDir, COPY_NAME)
        deleteWithSidecars(copy)
        try {
            opener.open(uri).use { input -> copy.outputStream().use { input.copyTo(it) } }
            val version = userVersion(copy)
            when {
                version < 1 -> RestoreResult.Unreadable
                version > DudeParkDatabase.VERSION -> RestoreResult.TooNew(version, DudeParkDatabase.VERSION)
                else -> mergeFrom(copy)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RestoreResult.Unreadable
        } finally {
            deleteWithSidecars(copy)
        }
    }

    private fun userVersion(file: File): Int =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }

    private suspend fun mergeFrom(file: File): RestoreResult {
        val backup = Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath).build()
        val fixes: List<LocationFixEntity>
        val estimates: List<ActivityEstimateEntity>
        val labels: List<LabelEntity>
        val marks: List<ParkingMarkEntity>
        val settings: SettingsSnapshot?
        try {
            // Opening the file migrates it; a file that isn't a Dude Park database fails here.
            fixes = backup.locationFixDao().getAll()
            estimates = backup.activityEstimateDao().getAll()
            labels = backup.labelDao().getAll()
            marks = backup.parkingMarkDao().getAll()
            settings = backup.settingsSnapshotDao().get()?.toModel()
        } finally {
            backup.close()
        }
        return try {
            lateinit var result: RestoreResult.Restored
            replacing { result = merge(fixes, estimates, labels, marks, settings) }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RestoreResult.Failed // the live database failed; the transaction was rolled back
        }
    }

    private suspend fun merge(
        fixes: List<LocationFixEntity>,
        estimates: List<ActivityEstimateEntity>,
        labels: List<LabelEntity>,
        marks: List<ParkingMarkEntity>,
        settings: SettingsSnapshot?,
    ): RestoreResult.Restored =
        live.withTransaction {
            val knownFixTimes = live.locationFixDao().times().toMutableSet()
            // add() is false for a time already present, also one repeated inside the backup itself
            val newFixes = fixes.filter { knownFixTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
            live.locationFixDao().insertAll(newFixes)
            val knownEstimateTimes = live.activityEstimateDao().times().toMutableSet()
            val newEstimates = estimates.filter { knownEstimateTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
            live.activityEstimateDao().insertAll(newEstimates)
            // Live labels win: a backup label keeps only the time no live label covers.
            val pieces = LabelRestore.piecesToAdd(live.labelDao().getAll().map { it.toModel() }, labels.map { it.toModel() })
            live.labelDao().insertAll(pieces.map { it.toEntity() })
            val labelsWithPieces = labels.count { backupLabel -> pieces.any { it.startMillis >= backupLabel.startMillis && it.endMillis <= backupLabel.endMillis } }
            // Parking marks merge like locs: an exact duplicate (time and place) is skipped.
            val knownMarks = live.parkingMarkDao().getAll().mapTo(mutableSetOf()) { Triple(it.timeMillis, it.lat, it.lon) }
            val newMarks = marks.filter { knownMarks.add(Triple(it.timeMillis, it.lat, it.lon)) }.map { it.copy(id = 0) }
            live.parkingMarkDao().insertAll(newMarks)
            RestoreResult.Restored(
                newFixes.size, fixes.size - newFixes.size, newEstimates.size, estimates.size - newEstimates.size, settings,
                pieces.size, labels.size - labelsWithPieces, newMarks.size, marks.size - newMarks.size,
            )
        }

    private fun deleteWithSidecars(file: File) {
        listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }

    private companion object {
        const val COPY_NAME = "restore-copy.db"
    }
}
