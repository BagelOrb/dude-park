package com.bagelorb.dudepark.core.export

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.bagelorb.dudepark.core.data.ActivityEstimateRepository
import com.bagelorb.dudepark.core.data.ClassCorrectionRepository
import com.bagelorb.dudepark.core.data.LocRepository
import com.bagelorb.dudepark.core.data.ParkingMarkRepository
import com.bagelorb.dudepark.core.data.RoomActivityEstimateRepository
import com.bagelorb.dudepark.core.data.RoomClassCorrectionRepository
import com.bagelorb.dudepark.core.data.RoomLocRepository
import com.bagelorb.dudepark.core.data.RoomParkingMarkRepository
import com.bagelorb.dudepark.core.database.DudeParkDatabase
import com.bagelorb.dudepark.core.database.toEntity
import com.bagelorb.dudepark.core.model.ActivityEstimate
import com.bagelorb.dudepark.core.model.ClassCorrection
import com.bagelorb.dudepark.core.model.Loc
import com.bagelorb.dudepark.core.model.ParkingMark
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The opened import as its logs to read (the parking marks and class corrections are the sender's, read-only). [close] releases
 * what they read from (the database); the file stays.
 */
class ImportedLog(
    val locs: LocRepository,
    val estimates: ActivityEstimateRepository,
    val parkingMarks: ParkingMarkRepository,
    val classCorrections: ClassCorrectionRepository,
    private val onClose: () -> Unit,
) : Closeable {
    override fun close() = onClose()
}

/** Where an opened import lives: one replaceable copy of the file's rows, apart from the user's own data. */
interface ImportStore {
    /**
     * Writes the rows as the new import and returns it opened. Atomic: on any failure (the exception is rethrown) the previous
     * import, if there is one, is untouched. The previous log is not closed: its owner closes it once nothing reads it.
     */
    suspend fun import(
        locs: List<Loc>,
        estimates: List<ActivityEstimate>,
        parkingMarks: List<ParkingMark>,
        classCorrections: List<ClassCorrection>,
    ): ImportedLog

    /** Deletes the import files (and any half-written one). Close the [ImportedLog] first. */
    suspend fun deleteFiles()
}

/**
 * The import as a second [DudeParkDatabase] (the same schema and entities as the user's, so no migration exists for it) in
 * `imported.db` inside [directory]. A new import is written in one transaction to `imported.db.tmp` and renamed over `imported.db`
 * only when complete, so a crash or error never leaves a half-written import and never touches the previous one. The rollback
 * journal (not WAL) keeps the file self-contained, so the rename moves everything.
 */
class RoomImportStore(
    private val context: Context,
    private val directory: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ImportStore {
    private val target = File(directory, FILE_NAME)
    private val temp = File(directory, "$FILE_NAME.tmp")
    private val lock = Mutex()

    override suspend fun import(
        locs: List<Loc>,
        estimates: List<ActivityEstimate>,
        parkingMarks: List<ParkingMark>,
        classCorrections: List<ClassCorrection>,
    ): ImportedLog =
        lock.withLock {
            withContext(dispatcher) {
                directory.mkdirs()
                deleteWithSidecars(temp)
                val writing = open(temp)
                var isWritten = false
                try {
                    writing.withTransaction {
                        writeInChunks(locs) { writing.locDao().insertAll(it.map(Loc::toEntity)) }
                        writeInChunks(estimates) { writing.activityEstimateDao().insertAll(it.map(ActivityEstimate::toEntity)) }
                        writeInChunks(parkingMarks) { writing.parkingMarkDao().insertAll(it.map(ParkingMark::toEntity)) }
                        writeInChunks(classCorrections) { writing.classCorrectionDao().insertAll(it.map(ClassCorrection::toEntity)) }
                    }
                    isWritten = true
                } finally {
                    writing.close()
                    if (!isWritten) deleteWithSidecars(temp)
                }
                deleteSidecars(temp)
                // rename(2) replaces the old file in one step (Files.move needs API 26; minSdk is 24).
                if (!temp.renameTo(target)) {
                    deleteWithSidecars(temp)
                    throw IOException("Could not replace $target")
                }
                val database = open(target)
                ImportedLog(
                    RoomLocRepository(database.locDao()), RoomActivityEstimateRepository(database.activityEstimateDao()),
                    RoomParkingMarkRepository(database.parkingMarkDao(), Clock.systemUTC()),
                    RoomClassCorrectionRepository(database.classCorrectionDao(), Clock.systemUTC()),
                    database::close,
                )
            }
        }

    override suspend fun deleteFiles() = lock.withLock {
        withContext(dispatcher) {
            deleteWithSidecars(temp)
            deleteWithSidecars(target)
        }
    }

    private fun open(file: File): DudeParkDatabase =
        Room.databaseBuilder(context, DudeParkDatabase::class.java, file.absolutePath)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()

    private suspend fun <T> writeInChunks(rows: List<T>, write: suspend (List<T>) -> Unit) {
        for (start in rows.indices step ExportWriter.CHUNK_SIZE) {
            write(rows.subList(start, minOf(start + ExportWriter.CHUNK_SIZE, rows.size)))
        }
    }

    private fun deleteSidecars(file: File) = SIDECARS.forEach { File(file.path + it).delete() }

    private fun deleteWithSidecars(file: File) {
        file.delete()
        deleteSidecars(file)
    }

    companion object {
        const val FILE_NAME = "imported.db"

        private val SIDECARS = listOf("-journal", "-wal", "-shm")
    }
}
