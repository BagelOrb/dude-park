package com.bagelorb.dudepark.core.backup

import com.bagelorb.dudepark.core.settings.SettingKeys
import com.bagelorb.dudepark.core.settings.Settings
import java.io.File
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where the backup copy goes. Throws if writing fails. */
fun interface BackupTarget {
    fun write(snapshot: File)
}

/** Android 9 and older: no backup copy. */
object NoBackupTarget : BackupTarget {
    override fun write(snapshot: File) = Unit
}

/** What the backup file writer remembers between runs (private app preferences; it goes away with the app). */
interface BackupState {
    /** Random id of this install, created once; it is in the names of this install's backup copies. */
    val installId: String

    /** The backup copies of this install that may be deleted when there are newer ones, newest first. */
    val copies: List<BackupCopy>

    /** Adds [copy] as the newest and remembers only what [keep] returns of the older ones. Returns the others. */
    fun addCopy(copy: BackupCopy, keep: (older: List<BackupCopy>) -> List<BackupCopy>): List<BackupCopy>

    /** When the last backup copy was written successfully, if ever. */
    var lastBackupAt: Instant?
}

/** A backup copy that this install made, at content URI [uri]. */
data class BackupCopy(val uri: String, val madeAt: Instant, val bytes: Long)

/** How many backup copies are kept, each the last of its day, and below which percentage of the size of another one holds much less. */
data class BackupKeeping(val days: Int, val muchLessPercent: Int) {
    /** Which of the [older] copies, newest first, stay beside [newest]. */
    fun keptBeside(newest: BackupCopy, older: List<BackupCopy>, zone: ZoneId): List<BackupCopy> {
        fun dayOf(copy: BackupCopy) = copy.madeAt.atZone(zone).toLocalDate()
        val lastOfDays = older.distinctBy(::dayOf).filter { dayOf(it) != dayOf(newest) }.take(days - 1)
        return older.filter { it in lastOfDays || newest.bytes * 100 < it.bytes * muchLessPercent }
    }
}

/** The [BackupKeeping] as set in [settings]. */
fun backupKeepingOf(settings: Settings) = BackupKeeping(settings[SettingKeys.BACKUP_DAYS], settings[SettingKeys.BACKUP_MUCH_LESS_PERCENT])

/** The `MediaStore` entries in `Documents/DudePark/`, as far as the writer needs them. */
interface BackupEntries {
    /** Deletes an entry this install created; does nothing if it is already gone or isn't ours. */
    fun delete(uri: String)

    /** Makes a new entry named [displayName]. */
    fun create(displayName: String): NewBackupEntry
}

class NewBackupEntry(val uri: String, val stream: OutputStream)

/**
 * Writes the backup copy as a new entry, completely, and only then deletes the older ones of this install that [keeping] doesn't keep, so
 * no copy is ever truncated half-way. A copy that holds much more than the new one stays: something may have gone wrong with the data.
 * Never touches files this install doesn't remember, such as those of an earlier install or from before the database got damaged.
 */
class MediaStoreBackupTarget(
    private val entries: BackupEntries,
    private val state: BackupState,
    private val clock: Clock,
    private val keeping: () -> BackupKeeping,
) : BackupTarget {
    override fun write(snapshot: File) {
        val now = clock.instant()
        val entry = entries.create("dudepark-backup-${NAME_TIME.format(now.atZone(clock.zone))}-${state.installId}.db")
        var isComplete = false
        try {
            entry.stream.use { out -> snapshot.inputStream().use { it.copyTo(out) } }
            isComplete = true
        } finally {
            if (!isComplete) entries.delete(entry.uri) // the partial copy; the previous ones stay untouched
        }
        val copy = BackupCopy(entry.uri, now, snapshot.length())
        state.addCopy(copy) { older -> keeping().keptBeside(copy, older, clock.zone) }.forEach { entries.delete(it.uri) }
    }

    private companion object {
        val NAME_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm", Locale.ROOT)
    }
}

/** Snapshot, then write it to the [target]; the real [DatabaseBackup]. */
class SnapshotBackup(
    private val snapshot: DatabaseSnapshot,
    private val target: BackupTarget,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Runs just before the snapshot is taken (the settings mirror is synced here). */
    private val beforeSnapshot: suspend () -> Unit,
) : DatabaseBackup {
    override suspend fun backUp() = withContext(dispatcher) {
        beforeSnapshot()
        val file = snapshot.take()
        try {
            target.write(file)
        } finally {
            file.delete()
        }
    }
}
