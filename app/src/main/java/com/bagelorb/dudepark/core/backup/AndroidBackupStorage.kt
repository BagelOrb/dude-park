package com.bagelorb.dudepark.core.backup

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.IOException
import java.io.OutputStream
import java.util.UUID

/** [BackupState] in private SharedPreferences. */
class SharedPreferencesBackupState(private val prefs: SharedPreferences) : BackupState {
    override val installId: String
        get() = prefs.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_INSTALL_ID, it).apply()
        }

    override var fileUri: String?
        get() = prefs.getString(KEY_FILE_URI, null)
        set(value) = prefs.edit().putString(KEY_FILE_URI, value).apply()

    companion object {
        const val FILE_NAME = "backup"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_FILE_URI = "file_uri"

        fun of(context: Context) = SharedPreferencesBackupState(context.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE))
    }
}

/** [BackupEntries] in `Documents/DudePark/` through `MediaStore` (Android 10+, no permission needed for our own entries). */
@RequiresApi(Build.VERSION_CODES.Q)
class MediaStoreBackupEntries(private val resolver: ContentResolver) : BackupEntries {
    private val collection: Uri = MediaStore.Files.getContentUri("external")

    override fun openExisting(uri: String): OutputStream? = try {
        resolver.openOutputStream(Uri.parse(uri), "wt")
    } catch (e: Exception) {
        // Deleted, or not ours (after a reinstall): FileNotFoundException, SecurityException, IllegalArgumentException.
        null
    }

    override fun create(displayName: String): NewBackupEntry {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, RELATIVE_PATH)
        }
        val uri = resolver.insert(collection, values) ?: throw IOException("MediaStore refused to create $displayName")
        val stream = resolver.openOutputStream(uri, "wt") ?: throw IOException("Can't write $uri")
        return NewBackupEntry(uri.toString(), stream)
    }

    companion object {
        const val RELATIVE_PATH = "Documents/DudePark/"
    }
}

/** [BackupFileOpener] for the URIs the system file picker returns. */
class ContentResolverBackupFileOpener(private val resolver: ContentResolver) : BackupFileOpener {
    override fun open(uri: String) = resolver.openInputStream(Uri.parse(uri)) ?: throw IOException("Can't read $uri")
}
