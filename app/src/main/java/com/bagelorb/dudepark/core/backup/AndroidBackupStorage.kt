package com.bagelorb.dudepark.core.backup

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * [BackupState] and [DatabaseDamageLog] in private SharedPreferences. They are one object, as damage changes both in one step. What is
 * about files is on disk when a call returns: the app may crash right after it.
 */
class SharedPreferencesBackupState(private val prefs: SharedPreferences) :
    BackupState,
    DatabaseDamageLog {
    override val installId: String
        get() = prefs.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit { putString(KEY_INSTALL_ID, it) }
        }

    override val copies: List<BackupCopy>
        get() = prefs.getString(KEY_COPIES, null)?.lines()?.mapNotNull(::copyOf) ?: listOfNotNull(copyOfEarlierVersion())

    @Synchronized
    override fun addCopy(copy: BackupCopy, keep: (older: List<BackupCopy>) -> List<BackupCopy>): List<BackupCopy> {
        val older = copies
        val kept = keep(older)
        prefs.edit(commit = true) { putString(KEY_COPIES, textOf(listOf(copy) + kept)) }
        return older.filter { dropped -> kept.none { it.uri == dropped.uri } }
    }

    override var lastBackupAt: Instant?
        get() = if (prefs.contains(KEY_LAST_BACKUP_AT)) Instant.ofEpochMilli(prefs.getLong(KEY_LAST_BACKUP_AT, 0)) else null
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LAST_BACKUP_AT) else putLong(KEY_LAST_BACKUP_AT, value.toEpochMilli())
        }

    private val _damage = MutableStateFlow(
        // Empty when there was no copy; not there without damage.
        prefs.getString(KEY_DAMAGED_COPY, null)?.let { DatabaseDamage(copyOf(it)) },
    )
    override val damage: StateFlow<DatabaseDamage?> = _damage

    @Synchronized
    override fun onDamaged(): Boolean {
        val isOnTop = _damage.value != null
        // Damaged again before the first time was dealt with: the copy from before that one has the most.
        val told = _damage.value?.takeIf { it.lastCopy != null } ?: DatabaseDamage(copies.firstOrNull())
        prefs.edit(commit = true) {
            putString(KEY_COPIES, "")
            putString(KEY_DAMAGED_COPY, textOf(listOfNotNull(told.lastCopy)))
        }
        _damage.value = told
        return isOnTop
    }

    @Synchronized
    override fun onDealtWith() {
        prefs.edit { remove(KEY_DAMAGED_COPY) }
        _damage.value = null
    }

    @Synchronized
    override fun tellAgain(damage: DatabaseDamage) {
        if (_damage.value?.lastCopy != null) return // damaged again meanwhile
        prefs.edit { putString(KEY_DAMAGED_COPY, textOf(listOfNotNull(damage.lastCopy))) }
        _damage.value = damage
    }

    /** Earlier versions kept one copy and only remembered where, not its size. */
    private fun copyOfEarlierVersion() =
        prefs.getString(KEY_FILE_URI, null)?.let { BackupCopy(it, lastBackupAt ?: Instant.EPOCH, bytes = null) }

    private fun textOf(copies: List<BackupCopy>) = copies.joinToString("\n") { "${it.madeAt.toEpochMilli()} ${it.bytes} ${it.uri}" }

    private fun copyOf(line: String): BackupCopy? {
        val (madeAt, bytes, uri) = line.split(" ", limit = 3).takeIf { it.size == 3 } ?: return null
        return BackupCopy(uri, Instant.ofEpochMilli(madeAt.toLong()), bytes.toLongOrNull())
    }

    companion object {
        const val FILE_NAME = "backup"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_COPIES = "copies"
        private const val KEY_DAMAGED_COPY = "damaged_copy"

        /** The one copy, as versions before [KEY_COPIES] stored it. */
        private const val KEY_FILE_URI = "file_uri"

        fun of(context: Context) = SharedPreferencesBackupState(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }
}

/** [BackupEntries] in `Documents/DudePark/` through `MediaStore` (no permission needed for our own entries). */
@RequiresApi(Build.VERSION_CODES.R)
class MediaStoreBackupEntries(
    private val resolver: ContentResolver,
    private val log: (message: String, error: Throwable) -> Unit,
) : BackupEntries {
    private val collection: Uri = MediaStore.Files.getContentUri("external")

    @Suppress("TooGenericExceptionCaught") // a leftover file must not fail a backup that was written, nor hide why one wasn't
    override fun delete(uri: String) {
        try {
            resolver.delete(uri.toUri(), null, null)
        } catch (e: Exception) {
            // E.g. not ours any more (SecurityException) or an unknown uri (IllegalArgumentException).
            log("Deleting a backup file failed", e)
        }
    }

    override fun create(displayName: String): NewBackupEntry {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused to create $displayName")
        val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("Can't write $uri")
        return NewBackupEntry(uri.toString(), stream)
    }

    override fun complete(uri: String) {
        val changed = resolver.update(uri.toUri(), ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        if (changed == 0) throw IOException("$uri stays pending")
    }

    @Suppress("TooGenericExceptionCaught") // whatever the provider throws, the size is unknown; logged
    override fun sizeOf(uri: String): Long? = try {
        resolver.openFileDescriptor(uri.toUri(), "r")?.use { it.statSize }?.takeIf { it >= 0 }
    } catch (e: Exception) {
        log("Reading the size of a backup file failed", e)
        null
    }

    companion object {
        const val RELATIVE_PATH = "Documents/DudePark/"
    }
}

/** [BackupFileOpener] for the URIs the system file picker returns. */
class ContentResolverBackupFileOpener(private val resolver: ContentResolver) : BackupFileOpener {
    override fun open(uri: String) = resolver.openInputStream(uri.toUri()) ?: throw IOException("Can't read $uri")
}
