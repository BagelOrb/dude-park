package com.bagelorb.dudepark.core.testing

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import org.robolectric.Robolectric

/** Another app's provider that refuses everything, as one does without a grant. Needs Robolectric. */
class RefusingProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        refuse()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = refuse()

    override fun getType(uri: Uri): String? = refuse()

    override fun insert(uri: Uri, values: ContentValues?): Uri = refuse()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = refuse()

    private fun refuse(): Nothing = throw SecurityException("refused")

    companion object {
        const val AUTHORITY = "com.example.refusing"

        fun register() {
            Robolectric.setupContentProvider(RefusingProvider::class.java, AUTHORITY)
        }
    }
}
