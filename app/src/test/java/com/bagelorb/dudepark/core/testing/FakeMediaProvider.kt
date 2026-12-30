package com.bagelorb.dudepark.core.testing

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileNotFoundException
import org.robolectric.Robolectric

/** In the place of Android's `MediaStore`: remembers what each entry was given and keeps its content in a file. Needs Robolectric. */
class FakeMediaProvider : ContentProvider() {
    /** The columns of each entry, by its id. */
    val entries = sortedMapOf<Long, ContentValues>()

    /** Whether an update changes nothing, as when the entry is gone. */
    var refusesUpdates = false

    fun fileOf(id: Long) = File(checkNotNull(context).cacheDir, "media-$id")

    override fun onCreate() = true

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val id = entries.size + 1L
        entries[id] = ContentValues(values)
        fileOf(id).writeBytes(byteArrayOf())
        return ContentUris.withAppendedId(uri, id)
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val entry = entries[ContentUris.parseId(uri)]
        if (entry == null || refusesUpdates) return 0
        entry.putAll(values)
        return 1
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        if (entries.remove(ContentUris.parseId(uri)) == null) 0 else 1

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val id = ContentUris.parseId(uri)
        if (id !in entries) throw FileNotFoundException("$uri")
        return ParcelFileDescriptor.open(fileOf(id), ParcelFileDescriptor.parseMode(mode))
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? =
        null

    override fun getType(uri: Uri): String? = null

    companion object {
        fun register(): FakeMediaProvider = Robolectric.setupContentProvider(FakeMediaProvider::class.java, MediaStore.AUTHORITY)
    }
}
