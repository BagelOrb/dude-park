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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What happened when a backup file was restored. */
sealed interface RestoreResult {
    /** The rows of the backup whose time wasn't stored yet were added; the others were skipped. */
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
 * older version), and adds its locs and activity estimates to [live], skipping rows whose time already exists.
 */
class BackupRestorer(
    private val context: Context,
    private val live: DudeParkDatabase,
    private val opener: BackupFileOpener,
    private val cacheDir: File,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val log: (message: String, error: Throwable) -> Unit,
    /** Called after the backup's rows were added to [live]. */
    private val onRestored: () -> Unit,
) : DatabaseRestore {
    @Suppress("TooGenericExceptionCaught") // any file, from any provider: whatever it throws, the answer is "unreadable"; logged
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
            log("Reading the backup file failed", e)
            RestoreResult.Unreadable
        } finally {
            deleteWithSidecars(copy)
        }
    }

    private fun userVersion(file: File): Int =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }

    @Suppress("TooGenericExceptionCaught") // whatever the merge throws, the transaction rolls back and the user is told; logged
    private suspend fun mergeFrom(file: File): RestoreResult {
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
                merge(rows, backup.spotPhotoDao()).also { onRestored() }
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

    /** Everything a backup file holds but the photos, which are too large to have all at once. */
    private class BackupRows(
        val locs: List<LocEntity>,
        val estimates: List<ActivityEstimateEntity>,
        val labels: List<LabelEntity>,
        val corrections: List<ClassCorrectionEntity>,
        val marks: List<ParkingMarkEntity>,
        val pins: List<ParkPinEntity>,
        val vehicles: List<VehicleEntity>,
        val settings: SettingsSnapshot?,
    )

    private suspend fun merge(rows: BackupRows, photos: SpotPhotoDao): RestoreResult.Restored = live.withTransaction {
        val knownLocTimes = live.locDao().times().toMutableSet()
        // add() is false for a time already present, also one repeated inside the backup itself
        val newLocs = rows.locs.filter { knownLocTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
        live.locDao().insertAll(newLocs)
        val knownEstimateTimes = live.activityEstimateDao().times().toMutableSet()
        val newEstimates = rows.estimates.filter { knownEstimateTimes.add(it.timeMillis) }.map { it.copy(id = 0) }
        live.activityEstimateDao().insertAll(newEstimates)
        // The screens show no labels, but none may be lost: a row with the same start, end and class is already there.
        val knownLabels = live.labelDao().getAll().mapTo(mutableSetOf(), ::identityOf)
        live.labelDao().insertAll(rows.labels.filter { knownLabels.add(identityOf(it)) }.map { it.copy(id = 0) })
        val corrections = live.classCorrectionDao()
        val knownCorrections = corrections.getAll().mapTo(mutableSetOf(), ::identityOf)
        corrections.insertAll(rows.corrections.filter { knownCorrections.add(identityOf(it)) }.map { it.copy(id = 0) })
        val marksAdded = mergeMarks(rows.marks, photos)
        val pinsAdded = mergePins(rows.pins, mergeVehicles(rows.vehicles), photos)
        RestoreResult.Restored(
            newLocs.size, rows.locs.size - newLocs.size, newEstimates.size, rows.estimates.size - newEstimates.size, rows.settings,
            marksAdded, rows.marks.size - marksAdded, pinsAdded, rows.pins.size - pinsAdded,
        )
    }

    /**
     * Adds the parking marks that aren't here yet and returns how many. One that is keeps its own place, which may be another since the
     * backup, and only gets a note or a photo it doesn't have.
     */
    private suspend fun mergeMarks(marks: List<ParkingMarkEntity>, photos: SpotPhotoDao): Int {
        val dao = live.parkingMarkDao()
        val known = dao.getAll().toMutableList()
        var added = 0
        marks.forEach { mark ->
            val here = known.firstOrNull { isSame(it, mark) }
            if (here == null) added++
            val id = here?.id ?: dao.insert(mark.copy(id = 0)).also { known += mark.copy(id = it) }
            if (here != null && here.note == null && mark.note != null) dao.update(here.copy(note = mark.note))
            mergePhoto(photos, SpotPhotoEntity.MARK, mark.id, id)
        }
        return added
    }

    /**
     * Adds the pins that aren't here yet and returns how many. One that is keeps its own state: it may have been removed since the backup.
     * It only gets what it doesn't have: a vehicle, the place the user put it, a note or a photo.
     */
    private suspend fun mergePins(pins: List<ParkPinEntity>, liveVehicleIds: Map<Long, Long>, photos: SpotPhotoDao): Int {
        val dao = live.parkPinDao()
        val known = dao.getAll().associateByTo(mutableMapOf(), ::identityOf)
        var added = 0
        pins.forEach { stored ->
            val pin = stored.copy(id = 0, vehicleId = stored.vehicleId?.let(liveVehicleIds::get))
            val here = known[identityOf(pin)]
            if (here == null) added++ else complete(here, pin)
            val id = here?.id ?: dao.insertAll(listOf(pin)).single().also { known[identityOf(pin)] = pin.copy(id = it) }
            mergePhoto(photos, SpotPhotoEntity.PIN, stored.id, id)
        }
        return added
    }

    private suspend fun complete(here: ParkPinEntity, pin: ParkPinEntity) {
        val details = live.pinDetailsDao()
        pin.vehicleId?.let { live.parkPinDao().link(here.id, it) }
        if (here.movedLat == null && pin.movedLat != null) {
            val saidMillis = listOfNotNull(here.saidMillis, pin.saidMillis).maxOrNull()
            details.move(here.id, pin.movedLat, pin.movedLon, pin.movedAccuracyMeters, saidMillis)
        }
        if (here.note == null && pin.note != null) details.setNote(here.id, pin.note)
    }

    private suspend fun mergePhoto(from: SpotPhotoDao, kind: String, backupId: Long, liveId: Long) {
        val photos = live.spotPhotoDao()
        if (photos.has(kind, liveId)) return
        from.get(kind, backupId)?.let { photos.put(SpotPhotoEntity(kind, liveId, it)) }
    }

    /**
     * Adds the vehicles that aren't here yet; one that is keeps its own state. Returns the ids they have here, by those in the backup.
     * Those that nothing was said about are left out and forgotten here: which pins are of one is worked out anew, now that there are more.
     */
    private suspend fun mergeVehicles(vehicles: List<VehicleEntity>): Map<Long, Long> {
        live.parkPinDao().forgetAllOthers()
        val known = live.vehicleDao().getAll().associateTo(mutableMapOf()) { identityOf(it) to it.id }
        return vehicles.filter { it.isTracked || it.toModel().isFormer }.associate { vehicle ->
            vehicle.id to known.getOrPut(identityOf(vehicle)) { live.vehicleDao().insert(vehicle.toModel().copy(id = 0).toEntity()) }
        }
    }

    /** What makes a vehicle the same one in two databases. */
    private fun identityOf(vehicle: VehicleEntity) = listOf(vehicle.transport, vehicle.createdMillis)

    /** Whether two databases have the same mark: by when it was made if it was moved since, or by what it says. */
    private fun isSame(one: ParkingMarkEntity, other: ParkingMarkEntity) = one.timeMillis == other.timeMillis &&
        (one.createdMillis == other.createdMillis || (one.lat == other.lat && one.lon == other.lon))

    /** What makes a label the same one in two databases. */
    private fun identityOf(label: LabelEntity) = listOf(label.startMillis, label.endMillis, label.labelClass)

    /** What makes a class correction the same one in two databases. */
    private fun identityOf(correction: ClassCorrectionEntity) =
        listOf(correction.startMillis, correction.endMillis, correction.activityClass, correction.createdMillis)

    /** What makes a pin the same one in two databases. */
    private fun identityOf(pin: ParkPinEntity) = listOf(pin.transport, pin.timeMillis, pin.lat, pin.lon)

    private fun deleteWithSidecars(file: File) {
        listOf("", "-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }
    }

    private companion object {
        const val COPY_NAME = "restore-copy.db"
    }
}
