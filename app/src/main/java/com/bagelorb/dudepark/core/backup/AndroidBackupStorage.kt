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

/** [BackupState] in private SharedPreferences. */
class SharedPreferencesBackupState(private val prefs: SharedPreferences) : BackupState {
    override val installId: String
        get() = prefs.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit { putString(KEY_INSTALL_ID, it) }
        }

    override var fileUri: String?
        get() = prefs.getString(KEY_FILE_URI, null)
        set(value) = prefs.edit { putString(KEY_FILE_URI, value) }

    override var lastBackupAt: Instant?
        get() = if (prefs.contains(KEY_LAST_BACKUP_AT)) Instant.ofEpochMilli(prefs.getLong(KEY_LAST_BACKUP_AT, 0)) else null
        set(value) = prefs.edit {
            if (value == null) remove(KEY_LAST_BACKUP_AT) else putLong(KEY_LAST_BACKUP_AT, value.toEpochMilli())
        }

    companion object {
        const val FILE_NAME = "backup"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_INSTALL_ID = "install_id"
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
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused to create $displayName")
        val stream = resolver.openOutputStream(uri, "w") ?: throw IOException("Can't write $uri")
        return NewBackupEntry(uri.toString(), stream)
    }

    companion object {
        const val RELATIVE_PATH = "Documents/DudePark/"
    }
}

/** [BackupFileOpener] for the URIs the system file picker returns. */
class ContentResolverBackupFileOpener(private val resolver: ContentResolver) : BackupFileOpener {
    override fun open(uri: String) = resolver.openInputStream(uri.toUri()) ?: throw IOException("Can't read $uri")
}
