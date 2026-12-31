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

    override fun copies(kind: BackupKind): List<BackupCopy> = copiesIn(KEYS_COPIES.getValue(kind), kind)
        ?: listOfNotNull(copyOfEarlierVersion().takeIf { kind == BackupKind.FULL })

    override var smallContent: String?
        get() = prefs.getString(KEY_SMALL_CONTENT, null)
        set(value) = prefs.edit { putString(KEY_SMALL_CONTENT, value) }

    @Synchronized
    override fun addCopy(copy: BackupCopy, keep: (older: List<BackupCopy>) -> List<BackupCopy>): List<BackupCopy> {
        val older = copies(copy.kind)
        val kept = keep(older)
        val full = copies(BackupKind.FULL)
        prefs.edit(commit = true) {
            // From here on lastBackupAt can be about a small copy, and no longer tells when the one of an earlier version was made.
            putString(KEYS_COPIES.getValue(BackupKind.FULL), textOf(full))
            putString(KEYS_COPIES.getValue(copy.kind), textOf(listOf(copy) + kept))
        }
        return older.filter { dropped -> kept.none { it.uri == dropped.uri } }
    }

    override var lastBackupAt: Instant?
        get() = if (prefs.contains(KEY_LAST_BACKUP_AT)) Instant.ofEpochMilli(prefs.getLong(KEY_LAST_BACKUP_AT, 0)) else null
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LAST_BACKUP_AT) else putLong(KEY_LAST_BACKUP_AT, value.toEpochMilli())
        }

    private val _damage = MutableStateFlow(storedDamage())
    override val damage: StateFlow<DatabaseDamage?> = _damage

    /** Null without damage: the text for the full copy is empty when there was none, and there also in what earlier versions stored. */
    private fun storedDamage(): DatabaseDamage? {
        if (!prefs.contains(KEYS_DAMAGED_COPIES.getValue(BackupKind.FULL))) return null
        return DatabaseDamage(newestFirst(BackupKind.entries.flatMap { copiesIn(KEYS_DAMAGED_COPIES.getValue(it), it).orEmpty() }))
    }

    private fun newestFirst(copies: List<BackupCopy>) = copies.sortedByDescending { it.madeAt }

    private fun SharedPreferences.Editor.putDamage(damage: DatabaseDamage) =
        KEYS_DAMAGED_COPIES.forEach { (kind, key) -> putString(key, textOf(damage.copies.filter { it.kind == kind })) }

    @Synchronized
    override fun onDamaged(): Boolean {
        val isOnTop = _damage.value != null
        // Damaged again before the first time was dealt with: the copies from before that one have the most, those since have the latest.
        val told = DatabaseDamage(
            newestFirst(_damage.value?.copies.orEmpty() + BackupKind.entries.mapNotNull { copies(it).firstOrNull() }),
        )
        prefs.edit(commit = true) {
            KEYS_COPIES.values.forEach { putString(it, "") }
            remove(KEY_SMALL_CONTENT)
            putDamage(told)
        }
        _damage.value = told
        return isOnTop
    }

    @Synchronized
    override fun keepOnly(copies: List<BackupCopy>) {
        val left = DatabaseDamage(copies)
        prefs.edit { putDamage(left) }
        _damage.value = left
    }

    @Synchronized
    override fun onDealtWith() {
        prefs.edit { KEYS_DAMAGED_COPIES.values.forEach { remove(it) } }
        _damage.value = null
    }

    @Synchronized
    override fun tellAgain(damage: DatabaseDamage) {
        if (_damage.value?.copies.orEmpty().isNotEmpty()) return // damaged again meanwhile
        prefs.edit { putDamage(damage) }
        _damage.value = damage
    }

    /** Earlier versions kept one copy and only remembered where, not its size. */
    private fun copyOfEarlierVersion() =
        prefs.getString(KEY_FILE_URI, null)?.let { BackupCopy(it, lastBackupAt ?: Instant.EPOCH, bytes = null, BackupKind.FULL) }

    private fun textOf(copies: List<BackupCopy>) = copies.joinToString("\n") { "${it.madeAt.toEpochMilli()} ${it.bytes} ${it.uri}" }

    private fun copiesIn(key: String, kind: BackupKind) = prefs.getString(key, null)?.lines()?.mapNotNull { copyOf(it, kind) }

    private fun copyOf(line: String, kind: BackupKind): BackupCopy? {
        val (madeAt, bytes, uri) = line.split(" ", limit = 3).takeIf { it.size == 3 } ?: return null
        return BackupCopy(uri, Instant.ofEpochMilli(madeAt.toLong()), bytes.toLongOrNull(), kind)
    }

    companion object {
        const val FILE_NAME = "backup"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_SMALL_CONTENT = "small_content"

        /** Those of the full copies are as versions without small ones stored them, when every copy was a full one. */
        private val KEYS_COPIES = mapOf(BackupKind.FULL to "copies", BackupKind.SMALL to "small_copies")
        private val KEYS_DAMAGED_COPIES = mapOf(BackupKind.FULL to "damaged_copy", BackupKind.SMALL to "damaged_small_copy")

        /** The one copy, as versions before [KEYS_COPIES] stored it. */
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
