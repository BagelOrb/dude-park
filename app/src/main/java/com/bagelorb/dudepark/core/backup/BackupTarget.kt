package com.bagelorb.dudepark.core.backup

import java.io.File
import java.io.OutputStream
import java.time.Instant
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
    /** Random id of this install, created once; it names this install's backup file. */
    val installId: String

    /** The content URI of the backup file this install created, if any. */
    var fileUri: String?

    /** When the last backup copy was written successfully, if ever. */
    var lastBackupAt: Instant?
}

/** The `MediaStore` entries in `Documents/DudePark/`, as far as the writer needs them. */
interface BackupEntries {
    /** Deletes an entry this install created; does nothing if it is already gone or isn't ours. */
    fun delete(uri: String)

    /** Makes a new entry named [displayName]. */
    fun create(displayName: String): NewBackupEntry
}

class NewBackupEntry(val uri: String, val stream: OutputStream)

/**
 * Writes the backup copy as a new entry, completely, and only then deletes the entry this install created for the
 * previous backup, so the only backup is never truncated half-way. Never touches files this install didn't create
 * (after a reinstall the remembered URI is gone, so the old file just stays).
 */
class MediaStoreBackupTarget(private val entries: BackupEntries, private val state: BackupState) : BackupTarget {
    override fun write(snapshot: File) {
        val previous = state.fileUri
        val entry = entries.create("dudepark-backup-${state.installId}.db")
        var isComplete = false
        try {
            entry.stream.use { out -> snapshot.inputStream().use { it.copyTo(out) } }
            isComplete = true
        } finally {
            if (!isComplete) entries.delete(entry.uri) // the partial copy; the previous backup stays untouched
        }
        state.fileUri = entry.uri
        previous?.let { entries.delete(it) }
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
