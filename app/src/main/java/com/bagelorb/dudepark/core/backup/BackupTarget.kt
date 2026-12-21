package com.bagelorb.dudepark.core.backup

import java.io.File
import java.io.OutputStream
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
}

/** The `MediaStore` entries in `Documents/DudePark/`, as far as the writer needs them. */
interface BackupEntries {
    /** Opens an entry this install created before, replacing its content; null if it is gone or can't be written. */
    fun openExisting(uri: String): OutputStream?

    /** Makes a new entry named [displayName]. */
    fun create(displayName: String): NewBackupEntry
}

class NewBackupEntry(val uri: String, val stream: OutputStream)

/**
 * Writes the backup copy to this install's own file: overwrites the remembered entry, or creates a new one when there is
 * none, or it is gone (e.g. after a reinstall, when the old file belongs to nobody anymore). Never touches other files.
 */
class MediaStoreBackupTarget(private val entries: BackupEntries, private val state: BackupState) : BackupTarget {
    override fun write(snapshot: File) {
        val existing = state.fileUri?.let { entries.openExisting(it) }
        if (existing != null) {
            existing.use { out -> snapshot.inputStream().use { it.copyTo(out) } }
        } else {
            val entry = entries.create("dudepark-backup-${state.installId}.db")
            state.fileUri = entry.uri
            entry.stream.use { out -> snapshot.inputStream().use { it.copyTo(out) } }
        }
    }
}

/** Snapshot, then write it to the [target]; the real [DatabaseBackup]. */
class SnapshotBackup(
    private val snapshot: DatabaseSnapshot,
    private val target: BackupTarget,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DatabaseBackup {
    override suspend fun backUp() = withContext(dispatcher) { target.write(snapshot.take()) }
}
